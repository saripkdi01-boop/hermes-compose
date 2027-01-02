// Package hermesbind: jembatan gomobile Kotlin-Go code87.
// Semua fungsi menerima/mengembalikan JSON string + error string,
// panic ditangkap dan diubah jadi error (tidak menyeberang jembatan).
// Secret tidak pernah masuk Go: hanya referensi Keystore.
package hermesbind

import (
	"encoding/json"
	"fmt"
	"time"

	service "id.sukiapps.hermes/hermes-service"
)

func guard(fn func() (string, error)) (out string, err error) {
	defer func() {
		if r := recover(); r != nil {
			out = ""
			err = fmt.Errorf("go panic ditangkap: %v", r)
		}
	}()
	return fn()
}

func guardErr(fn func() (string, error)) string {
	_, err := guard(fn)
	if err != nil {
		return err.Error()
	}
	return ""
}

func open(path string) (*service.Store, error) { return service.Open(path) }

// Version bukti Go aktif di APK.
func Version() string { return "hermes-go-service schema1 go1.27.5" }

// SnapshotJSON state jaringan agent dari store Go durable.
func SnapshotJSON(path string) (string, error) {
	return guard(func() (string, error) {
		s, err := open(path)
		if err != nil {
			return "", err
		}
		b, err := json.Marshal(s.Snapshot())
		return string(b), err
	})
}

func AddAccount(path, provider, label string) string {
	return guardErr(func() (string, error) {
		s, err := open(path)
		if err != nil {
			return "", err
		}
		return "", s.AddAccount(service.Account{Provider: provider, Label: label})
	})
}

func AddAgent(path, name, role, accountID string) string {
	return guardErr(func() (string, error) {
		s, err := open(path)
		if err != nil {
			return "", err
		}
		return "", s.AddAgent(service.Agent{Name: name, Role: role, AccountID: accountID})
	})
}

func AddSchedule(path, title, cron string, needsApproval bool, agentID string) string {
	return guardErr(func() (string, error) {
		s, err := open(path)
		if err != nil {
			return "", err
		}
		return "", s.AddSchedule(service.Schedule{
			Title: title, Cron: cron, Enabled: true,
			NeedsAppr: needsApproval, AgentID: agentID,
		})
	})
}

// ClaimDueJSON klaim slot cron jatuh tempo, balikan JSON job baru.
func ClaimDueJSON(path string, unixMillis int64) (string, error) {
	return guard(func() (string, error) {
		s, err := open(path)
		if err != nil {
			return "", err
		}
		jobs, err := s.ClaimDue(time.UnixMilli(unixMillis))
		if err != nil {
			return "", err
		}
		if jobs == nil {
			jobs = []service.Job{}
		}
		b, err := json.Marshal(jobs)
		return string(b), err
	})
}

func DecideApproval(path, id string, approved bool) string {
	return guardErr(func() (string, error) {
		s, err := open(path)
		if err != nil {
			return "", err
		}
		return "", s.DecideApproval(id, approved)
	})
}

func VerifyAudit(path string) bool {
	ok := false
	_, _ = guard(func() (string, error) {
		s, err := open(path)
		if err != nil {
			return "", err
		}
		ok = s.VerifyAudit()
		return "", nil
	})
	return ok
}
