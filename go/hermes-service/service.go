// Package service adalah lapisan layanan Go Hermes code87:
// jaringan agent, scheduler cron durable, relay event progres, audit.
// Stdlib saja. Secret tidak pernah masuk paket ini: entitas hanya
// menyimpan referensi Keystore (secretRef), bukan nilai secret.
package service

import (
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"
)

const SchemaVersion = 1

type Account struct {
	ID        string `json:"id"`
	Provider  string `json:"provider"` // mis. "muse", "github", "telegram"
	Label     string `json:"label"`
	SecretRef string `json:"secretRef,omitempty"` // referensi Keystore, bukan secret
	Status    string `json:"status"`              // unknown|connected|needs_login|error
	CreatedAt int64  `json:"createdAt"`
}

type Agent struct {
	ID        string `json:"id"`
	AccountID string `json:"accountId"`
	Name      string `json:"name"`
	Role      string `json:"role"` // commander|worker|reviewer
	Status    string `json:"status"`
	CreatedAt int64  `json:"createdAt"`
}

type Job struct {
	ID             string `json:"id"`
	AgentID        string `json:"agentId"`
	Title          string `json:"title"`
	Status         string `json:"status"` // queued|running|checkpoint|waiting_approval|paused|completed|failed|cancelled
	Progress       int    `json:"progress"`
	IdempotencyKey string `json:"idempotencyKey"`
	CreatedAt      int64  `json:"createdAt"`
	UpdatedAt      int64  `json:"updatedAt"`
}

type Schedule struct {
	ID         string `json:"id"`
	AgentID    string `json:"agentId"`
	Title      string `json:"title"`
	Cron       string `json:"cron"` // 5-field: menit jam tgl bulan hari
	Prompt     string `json:"prompt"`
	Enabled    bool   `json:"enabled"`
	Misfire    string `json:"misfire"` // skip|run_once
	NeedsAppr  bool   `json:"needsApproval"`
	LastSlot   string `json:"lastSlot,omitempty"`
	CreatedAt  int64  `json:"createdAt"`
}

type Approval struct {
	ID        string `json:"id"`
	JobID     string `json:"jobId"`
	Summary   string `json:"summary"`
	Status    string `json:"status"` // pending|approved|rejected
	CreatedAt int64  `json:"createdAt"`
	DecidedAt int64  `json:"decidedAt,omitempty"`
}

type AuditEvent struct {
	Seq     int64  `json:"seq"`
	At      int64  `json:"at"`
	Kind    string `json:"kind"`
	Detail  string `json:"detail"`
	Prev    string `json:"prevHash"`
	Hash    string `json:"hash"`
}

type State struct {
	Schema    int          `json:"schema"`
	Accounts  []Account    `json:"accounts"`
	Agents    []Agent      `json:"agents"`
	Jobs      []Job        `json:"jobs"`
	Schedules []Schedule   `json:"schedules"`
	Approvals []Approval   `json:"approvals"`
	Audit     []AuditEvent `json:"audit"`
	Claims    []string     `json:"claims"` // idempotency slot cron terpakai
}

// Store durable: JSON atomik (tmp+rename), mutex, audit hash-chain.
type Store struct {
	mu   sync.Mutex
	path string
	st   State
	now  func() time.Time
}

func Open(path string) (*Store, error) {
	s := &Store{path: path, now: time.Now, st: State{Schema: SchemaVersion}}
	b, err := os.ReadFile(path)
	if errors.Is(err, os.ErrNotExist) {
		return s, nil
	}
	if err != nil {
		return nil, err
	}
	if err := json.Unmarshal(b, &s.st); err != nil {
		return nil, fmt.Errorf("state rusak: %w", err)
	}
	if s.st.Schema != SchemaVersion {
		return nil, fmt.Errorf("schema %d tidak didukung (butuh %d)", s.st.Schema, SchemaVersion)
	}
	// Recovery: job running/waiting dari proses lama -> paused (anti dobel).
	for i := range s.st.Jobs {
		if s.st.Jobs[i].Status == "running" || s.st.Jobs[i].Status == "waiting_approval" {
			s.st.Jobs[i].Status = "paused"
		}
	}
	return s, nil
}

func (s *Store) saveLocked() error {
	b, err := json.MarshalIndent(s.st, "", "  ")
	if err != nil {
		return err
	}
	if err := os.MkdirAll(filepath.Dir(s.path), 0o700); err != nil {
		return err
	}
	tmp := s.path + ".tmp"
	if err := os.WriteFile(tmp, b, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, s.path)
}

func (s *Store) auditLocked(kind, detail string) {
	prev := ""
	if n := len(s.st.Audit); n > 0 {
		prev = s.st.Audit[n-1].Hash
	}
	ev := AuditEvent{Seq: int64(len(s.st.Audit)) + 1, At: s.now().UnixMilli(), Kind: kind, Detail: redact(detail), Prev: prev}
	sum := sha256.Sum256([]byte(prev + "|" + strconv.FormatInt(ev.Seq, 10) + "|" + kind + "|" + ev.Detail))
	ev.Hash = hex.EncodeToString(sum[:])
	s.st.Audit = append(s.st.Audit, ev)
}

// VerifyAudit memeriksa rantai hash utuh.
func (s *Store) VerifyAudit() bool {
	s.mu.Lock()
	defer s.mu.Unlock()
	prev := ""
	for _, ev := range s.st.Audit {
		if ev.Prev != prev {
			return false
		}
		sum := sha256.Sum256([]byte(prev + "|" + strconv.FormatInt(ev.Seq, 10) + "|" + ev.Kind + "|" + ev.Detail))
		if hex.EncodeToString(sum[:]) != ev.Hash {
			return false
		}
		prev = ev.Hash
	}
	return true
}

var secretHints = []string{"password", "token=", "api_key", "apikey", "secret=", "bearer ", "cookie="}

func redact(s string) string {
	low := strings.ToLower(s)
	for _, h := range secretHints {
		if strings.Contains(low, h) {
			return "[diredaksi: mengandung pola secret]"
		}
	}
	if len(s) > 300 {
		return s[:300]
	}
	return s
}

// ValidateAccount menolak pola terlarang: cookie import, proxy rotasi,
// account stacking. Hanya akun sah sendiri via login resmi/API key resmi.
func ValidateAccount(a Account) error {
	if strings.TrimSpace(a.Label) == "" || strings.TrimSpace(a.Provider) == "" {
		return errors.New("provider dan label wajib")
	}
	joined := strings.ToLower(a.Provider + " " + a.Label + " " + a.SecretRef)
	for _, bad := range []string{"cookie", "proxy", "stacking", "session_import", "token_import"} {
		if strings.Contains(joined, bad) {
			return fmt.Errorf("dilarang: %s (akun sah sendiri, login resmi saja)", bad)
		}
	}
	return nil
}

func (s *Store) AddAccount(a Account) error {
	if err := ValidateAccount(a); err != nil {
		return err
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if a.ID == "" {
		a.ID = fmt.Sprintf("acc-%d", s.now().UnixNano())
	}
	if a.Status == "" {
		a.Status = "unknown"
	}
	a.CreatedAt = s.now().UnixMilli()
	s.st.Accounts = append(s.st.Accounts, a)
	s.auditLocked("account.add", a.Provider+"/"+a.Label)
	return s.saveLocked()
}

func (s *Store) AddAgent(a Agent) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	if a.ID == "" {
		a.ID = fmt.Sprintf("agt-%d", s.now().UnixNano())
	}
	if a.Role == "" {
		a.Role = "worker"
	}
	if a.Status == "" {
		a.Status = "idle"
	}
	a.CreatedAt = s.now().UnixMilli()
	s.st.Agents = append(s.st.Agents, a)
	s.auditLocked("agent.add", a.Name+" ("+a.Role+")")
	return s.saveLocked()
}

// EnqueueJob idempoten: kunci sama -> job lama dikembalikan.
func (s *Store) EnqueueJob(j Job) (Job, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if j.IdempotencyKey != "" {
		for _, old := range s.st.Jobs {
			if old.IdempotencyKey == j.IdempotencyKey {
				return old, nil
			}
		}
	}
	if j.ID == "" {
		j.ID = fmt.Sprintf("job-%d", s.now().UnixNano())
	}
	j.Status = "queued"
	j.CreatedAt = s.now().UnixMilli()
	j.UpdatedAt = j.CreatedAt
	s.st.Jobs = append(s.st.Jobs, j)
	s.auditLocked("job.enqueue", j.Title)
	return j, s.saveLocked()
}

func (s *Store) SetJobProgress(id, status string, progress int) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	for i := range s.st.Jobs {
		if s.st.Jobs[i].ID == id {
			if progress < 0 {
				progress = 0
			}
			if progress > 100 {
				progress = 100
			}
			s.st.Jobs[i].Status = status
			s.st.Jobs[i].Progress = progress
			s.st.Jobs[i].UpdatedAt = s.now().UnixMilli()
			s.auditLocked("job.progress", id+" "+status+" "+strconv.Itoa(progress)+"%")
			return s.saveLocked()
		}
	}
	return errors.New("job tidak ditemukan")
}

func (s *Store) AddSchedule(sc Schedule) error {
	if _, err := ParseCron(sc.Cron); err != nil {
		return err
	}
	s.mu.Lock()
	defer s.mu.Unlock()
	if sc.ID == "" {
		sc.ID = fmt.Sprintf("sch-%d", s.now().UnixNano())
	}
	if sc.Misfire == "" {
		sc.Misfire = "skip"
	}
	sc.CreatedAt = s.now().UnixMilli()
	s.st.Schedules = append(s.st.Schedules, sc)
	s.auditLocked("schedule.add", sc.Title+" ["+sc.Cron+"]")
	return s.saveLocked()
}

// ClaimDue mengklaim slot cron yang jatuh tempo secara atomik.
// Slot yang sama tidak pernah diklaim dua kali (idempotency per slot),
// termasuk setelah proses dibuat ulang, karena klaim tersimpan durable.
func (s *Store) ClaimDue(at time.Time) ([]Job, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	var out []Job
	changed := false
	for i := range s.st.Schedules {
		sc := &s.st.Schedules[i]
		if !sc.Enabled {
			continue
		}
		cron, err := ParseCron(sc.Cron)
		if err != nil {
			continue
		}
		slot := cron.SlotKey(at)
		if slot == "" || slot == sc.LastSlot {
			continue
		}
		claim := sc.ID + "@" + slot
		seen := false
		for _, c := range s.st.Claims {
			if c == claim {
				seen = true
				break
			}
		}
		sc.LastSlot = slot
		changed = true
		if seen {
			continue
		}
		s.st.Claims = append(s.st.Claims, claim)
		job := Job{
			ID: fmt.Sprintf("job-%d", s.now().UnixNano()), AgentID: sc.AgentID,
			Title: sc.Title, Status: "queued", IdempotencyKey: claim,
			CreatedAt: s.now().UnixMilli(), UpdatedAt: s.now().UnixMilli(),
		}
		if sc.NeedsAppr {
			job.Status = "waiting_approval"
			s.st.Approvals = append(s.st.Approvals, Approval{
				ID: fmt.Sprintf("apr-%d", s.now().UnixNano()), JobID: job.ID,
				Summary: "Jadwal: " + sc.Title, Status: "pending", CreatedAt: s.now().UnixMilli(),
			})
		}
		s.st.Jobs = append(s.st.Jobs, job)
		s.auditLocked("schedule.claim", sc.Title+" slot "+slot)
		out = append(out, job)
	}
	if changed {
		if err := s.saveLocked(); err != nil {
			return nil, err
		}
	}
	return out, nil
}

func (s *Store) DecideApproval(id string, approved bool) error {
	s.mu.Lock()
	defer s.mu.Unlock()
	for i := range s.st.Approvals {
		if s.st.Approvals[i].ID == id && s.st.Approvals[i].Status == "pending" {
			if approved {
				s.st.Approvals[i].Status = "approved"
			} else {
				s.st.Approvals[i].Status = "rejected"
			}
			s.st.Approvals[i].DecidedAt = s.now().UnixMilli()
			for j := range s.st.Jobs {
				if s.st.Jobs[j].ID == s.st.Approvals[i].JobID {
					if approved {
						s.st.Jobs[j].Status = "queued"
					} else {
						s.st.Jobs[j].Status = "cancelled"
					}
				}
			}
			s.auditLocked("approval.decide", id+" "+s.st.Approvals[i].Status)
			return s.saveLocked()
		}
	}
	return errors.New("approval pending tidak ditemukan")
}

// Snapshot salinan state untuk UI/panel (tanpa secret, memang tidak ada).
func (s *Store) Snapshot() State {
	s.mu.Lock()
	defer s.mu.Unlock()
	cp := s.st
	cp.Jobs = append([]Job(nil), s.st.Jobs...)
	sort.Slice(cp.Jobs, func(i, j int) bool { return cp.Jobs[i].CreatedAt > cp.Jobs[j].CreatedAt })
	return cp
}

// --- Cron 5-field sederhana: *, */n, angka, daftar koma, rentang a-b ---
type Cron struct{ fields [5]map[int]bool }

func ParseCron(expr string) (*Cron, error) {
	parts := strings.Fields(expr)
	if len(parts) != 5 {
		return nil, fmt.Errorf("cron harus 5 field: %q", expr)
	}
	ranges := [][2]int{{0, 59}, {0, 23}, {1, 31}, {1, 12}, {0, 6}}
	c := &Cron{}
	for i, p := range parts {
		set := map[int]bool{}
		for _, item := range strings.Split(p, ",") {
			step := 1
			base := item
			if idx := strings.Index(item, "/"); idx >= 0 {
				base = item[:idx]
				n, err := strconv.Atoi(item[idx+1:])
				if err != nil || n <= 0 {
					return nil, fmt.Errorf("step cron tidak valid: %q", item)
				}
				step = n
			}
			lo, hi := ranges[i][0], ranges[i][1]
			if base != "*" {
				if j := strings.Index(base, "-"); j >= 0 {
					a, err1 := strconv.Atoi(base[:j])
					b, err2 := strconv.Atoi(base[j+1:])
					if err1 != nil || err2 != nil {
						return nil, fmt.Errorf("rentang cron tidak valid: %q", item)
					}
					lo, hi = a, b
				} else {
					v, err := strconv.Atoi(base)
					if err != nil {
						return nil, fmt.Errorf("nilai cron tidak valid: %q", item)
					}
					lo, hi = v, v
				}
			}
			if lo < ranges[i][0] || hi > ranges[i][1] || lo > hi {
				return nil, fmt.Errorf("cron di luar rentang: %q", item)
			}
			for v := lo; v <= hi; v += step {
				set[v] = true
			}
		}
		c.fields[i] = set
	}
	return c, nil
}

// SlotKey kunci slot menit bila waktu cocok, "" bila tidak.
func (c *Cron) SlotKey(t time.Time) string {
	vals := []int{t.Minute(), t.Hour(), t.Day(), int(t.Month()), int(t.Weekday())}
	for i, v := range vals {
		if !c.fields[i][v] {
			return ""
		}
	}
	return t.Format("2006-01-02T15:04")
}
