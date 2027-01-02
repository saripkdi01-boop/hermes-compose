package service

import (
	"path/filepath"
	"sync"
	"testing"
	"time"
)

func openTmp(t *testing.T) *Store {
	t.Helper()
	s, err := Open(filepath.Join(t.TempDir(), "state.json"))
	if err != nil {
		t.Fatal(err)
	}
	return s
}

func TestCronParseDanSlot(t *testing.T) {
	c, err := ParseCron("*/15 7-18 * * 1-5")
	if err != nil {
		t.Fatal(err)
	}
	senin := time.Date(2027, 1, 4, 7, 15, 0, 0, time.UTC) // Senin
	if c.SlotKey(senin) == "" {
		t.Fatal("slot Senin 07:15 harus cocok")
	}
	if c.SlotKey(senin.Add(7*time.Minute)) != "" {
		t.Fatal("07:22 tidak boleh cocok")
	}
	if _, err := ParseCron("61 * * * *"); err == nil {
		t.Fatal("menit 61 harus ditolak")
	}
	if _, err := ParseCron("* * *"); err == nil {
		t.Fatal("3 field harus ditolak")
	}
}

func TestClaimDueIdempotenDanDurable(t *testing.T) {
	path := filepath.Join(t.TempDir(), "state.json")
	s, _ := Open(path)
	if err := s.AddSchedule(Schedule{ID: "s1", Title: "Brief pagi", Cron: "30 7 * * *", Enabled: true}); err != nil {
		t.Fatal(err)
	}
	at := time.Date(2027, 1, 2, 7, 30, 0, 0, time.UTC)
	jobs, err := s.ClaimDue(at)
	if err != nil || len(jobs) != 1 {
		t.Fatalf("klaim pertama: %v %d", err, len(jobs))
	}
	jobs, _ = s.ClaimDue(at)
	if len(jobs) != 0 {
		t.Fatal("klaim slot sama kedua harus kosong")
	}
	// Proses dibuat ulang: klaim tetap tidak dobel.
	s2, err := Open(path)
	if err != nil {
		t.Fatal(err)
	}
	jobs, _ = s2.ClaimDue(at)
	if len(jobs) != 0 {
		t.Fatal("setelah reopen slot sama tidak boleh diklaim lagi")
	}
	if !s2.VerifyAudit() {
		t.Fatal("audit hash-chain harus utuh")
	}
}

func TestApprovalDanRecovery(t *testing.T) {
	path := filepath.Join(t.TempDir(), "state.json")
	s, _ := Open(path)
	_ = s.AddSchedule(Schedule{ID: "s2", Title: "Berisiko", Cron: "0 9 * * *", Enabled: true, NeedsAppr: true})
	jobs, _ := s.ClaimDue(time.Date(2027, 1, 2, 9, 0, 0, 0, time.UTC))
	if len(jobs) != 1 || jobs[0].Status != "waiting_approval" {
		t.Fatalf("job berisiko harus menunggu approval: %+v", jobs)
	}
	snap := s.Snapshot()
	if len(snap.Approvals) != 1 {
		t.Fatal("approval pending harus ada")
	}
	if err := s.DecideApproval(snap.Approvals[0].ID, true); err != nil {
		t.Fatal(err)
	}
	// Job running saat proses mati -> paused setelah reopen.
	_ = s.SetJobProgress(jobs[0].ID, "running", 40)
	s2, _ := Open(path)
	for _, j := range s2.Snapshot().Jobs {
		if j.ID == jobs[0].ID && j.Status != "paused" {
			t.Fatalf("recovery harus paused, dapat %s", j.Status)
		}
	}
}

func TestValidasiAkunDanRedaksi(t *testing.T) {
	s := openTmp(t)
	if err := s.AddAccount(Account{Provider: "muse", Label: "cookie import saya"}); err == nil {
		t.Fatal("cookie import harus ditolak")
	}
	if err := s.AddAccount(Account{Provider: "muse", Label: "Surya utama", SecretRef: "keystore:muse-main"}); err != nil {
		t.Fatal(err)
	}
	j, _ := s.EnqueueJob(Job{Title: "token=abc123 bocor", IdempotencyKey: "k1"})
	j2, _ := s.EnqueueJob(Job{Title: "dobel", IdempotencyKey: "k1"})
	if j.ID != j2.ID {
		t.Fatal("idempotency job gagal")
	}
	for _, ev := range s.Snapshot().Audit {
		if ev.Detail == "token=abc123 bocor" {
			t.Fatal("audit tidak boleh menyimpan pola secret")
		}
	}
}

func TestKonkurenClaim(t *testing.T) {
	s := openTmp(t)
	_ = s.AddSchedule(Schedule{ID: "s3", Title: "Serentak", Cron: "0 8 * * *", Enabled: true})
	at := time.Date(2027, 1, 2, 8, 0, 0, 0, time.UTC)
	var wg sync.WaitGroup
	total := make(chan int, 8)
	for i := 0; i < 8; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			jobs, _ := s.ClaimDue(at)
			total <- len(jobs)
		}()
	}
	wg.Wait()
	close(total)
	sum := 0
	for n := range total {
		sum += n
	}
	if sum != 1 {
		t.Fatalf("klaim konkuren harus tepat 1, dapat %d", sum)
	}
}
