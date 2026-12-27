package main

import (
	"encoding/json"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"
)

type CustomShortcut struct {
	ID            string `json:"id"`
	TriggerPhrase string `json:"triggerPhrase"`
	TargetCommand string `json:"targetCommand"`
}

type HistoryEntry struct {
	ID        string   `json:"id"`
	Timestamp int64    `json:"timestamp"`
	Input     string   `json:"input"`
	Reply     string   `json:"reply"`
	Tools     []string `json:"tools"`
}

type AppConfig struct {
	OpenAIKey      string `json:"openAiKey"`
	OpenAIVoice    string `json:"openAiVoice"`
	TTSEnabled     bool   `json:"ttsEnabled"`
	FreeAIEnabled  bool   `json:"freeAiEnabled"`
	HandsFree      bool   `json:"handsFree"`
	PreferredVoice string `json:"preferredVoice"`
}

type FriendMemory struct {
	UserName string   `json:"userName"`
	Facts    []string `json:"facts"`
}

type Store struct {
	mu        sync.Mutex
	dir       string
	Config    AppConfig
	Memory    FriendMemory
	Shortcuts []CustomShortcut
	History   []HistoryEntry
}

func NewStore() *Store {
	base, err := os.UserConfigDir()
	if err != nil || base == "" {
		base = "."
	}
	dir := filepath.Join(base, "LaylaAI")
	_ = os.MkdirAll(dir, 0o755)

	s := &Store{
		dir: dir,
		Config: AppConfig{
			OpenAIVoice:   "nova",
			TTSEnabled:    true,
			FreeAIEnabled: true,
			HandsFree:     false,
		},
		Shortcuts: defaultShortcuts(),
	}
	s.load()
	return s
}

func defaultShortcuts() []CustomShortcut {
	return []CustomShortcut{
		{ID: "sc_work", TriggerPhrase: "وضع الشغل", TargetCommand: "افتح كروم وافتح الملاحظات"},
		{ID: "sc_music", TriggerPhrase: "روّقني", TargetCommand: "شغّل عمرو دياب على يوتيوب"},
	}
}

func (s *Store) load() {
	s.mu.Lock()
	defer s.mu.Unlock()
	if b, err := os.ReadFile(filepath.Join(s.dir, "config.json")); err == nil {
		_ = json.Unmarshal(b, &s.Config)
		if s.Config.OpenAIVoice == "" {
			s.Config.OpenAIVoice = "nova"
		}
	}
	if b, err := os.ReadFile(filepath.Join(s.dir, "memory.json")); err == nil {
		_ = json.Unmarshal(b, &s.Memory)
	}
	if b, err := os.ReadFile(filepath.Join(s.dir, "shortcuts.json")); err == nil {
		var list []CustomShortcut
		if json.Unmarshal(b, &list) == nil && len(list) > 0 {
			s.Shortcuts = list
		}
	}
	if b, err := os.ReadFile(filepath.Join(s.dir, "history.json")); err == nil {
		_ = json.Unmarshal(b, &s.History)
	}
}

func (s *Store) saveFile(name string, v any) {
	b, err := json.MarshalIndent(v, "", "  ")
	if err == nil {
		_ = os.WriteFile(filepath.Join(s.dir, name), b, 0o600)
	}
}

func (s *Store) SaveConfig(cfg AppConfig) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if cfg.OpenAIVoice == "" {
		cfg.OpenAIVoice = "nova"
	}
	// Preserve existing key if UI sent masked empty string intentionally when already set? Handled explicitly by API.
	s.Config = cfg
	s.saveFile("config.json", s.Config)
}

func (s *Store) SetUserName(name string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.Memory.UserName = strings.TrimSpace(name)
	s.saveFile("memory.json", s.Memory)
}

func (s *Store) LearnFact(fact string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	clean := strings.TrimSpace(fact)
	if clean == "" {
		return
	}
	filtered := make([]string, 0, len(s.Memory.Facts)+1)
	filtered = append(filtered, clean)
	for _, f := range s.Memory.Facts {
		if !strings.EqualFold(f, clean) {
			filtered = append(filtered, f)
		}
	}
	if len(filtered) > 40 {
		filtered = filtered[:40]
	}
	s.Memory.Facts = filtered
	s.saveFile("memory.json", s.Memory)
}

func (s *Store) ForgetFact(fact string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	out := make([]string, 0, len(s.Memory.Facts))
	for _, f := range s.Memory.Facts {
		if f != fact {
			out = append(out, f)
		}
	}
	s.Memory.Facts = out
	s.saveFile("memory.json", s.Memory)
}

func (s *Store) ClearMemory() {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.Memory = FriendMemory{}
	s.saveFile("memory.json", s.Memory)
}

func (s *Store) BuildFriendContext() string {
	s.mu.Lock()
	defer s.mu.Unlock()
	var parts []string
	if s.Memory.UserName != "" {
		parts = append(parts, "اسم صاحبك: "+s.Memory.UserName+".")
	}
	if len(s.Memory.Facts) > 0 {
		limit := len(s.Memory.Facts)
		if limit > 12 {
			limit = 12
		}
		parts = append(parts, "حاجات تعرفيها عنه: "+strings.Join(s.Memory.Facts[:limit], "؛ ")+".")
	}
	return strings.Join(parts, " ")
}

func (s *Store) AddShortcut(trigger, command string) []CustomShortcut {
	s.mu.Lock()
	defer s.mu.Unlock()
	t := strings.TrimSpace(trigger)
	c := strings.TrimSpace(command)
	if t == "" || c == "" {
		return s.Shortcuts
	}
	updated := []CustomShortcut{{
		ID:            "sc_" + time.Now().Format("20060102150405"),
		TriggerPhrase: t,
		TargetCommand: c,
	}}
	for _, sc := range s.Shortcuts {
		if !strings.EqualFold(sc.TriggerPhrase, t) {
			updated = append(updated, sc)
		}
	}
	if len(updated) > 30 {
		updated = updated[:30]
	}
	s.Shortcuts = updated
	s.saveFile("shortcuts.json", s.Shortcuts)
	return s.Shortcuts
}

func (s *Store) RemoveShortcut(id string) []CustomShortcut {
	s.mu.Lock()
	defer s.mu.Unlock()
	out := make([]CustomShortcut, 0, len(s.Shortcuts))
	for _, sc := range s.Shortcuts {
		if sc.ID != id {
			out = append(out, sc)
		}
	}
	s.Shortcuts = out
	s.saveFile("shortcuts.json", s.Shortcuts)
	return s.Shortcuts
}

func (s *Store) MatchShortcut(input string) string {
	s.mu.Lock()
	defer s.mu.Unlock()
	clean := strings.ToLower(strings.TrimSpace(input))
	if clean == "" {
		return ""
	}
	for _, sc := range s.Shortcuts {
		t := strings.ToLower(strings.TrimSpace(sc.TriggerPhrase))
		if t != "" && (clean == t || strings.Contains(clean, t)) {
			return sc.TargetCommand
		}
	}
	return ""
}

func (s *Store) AppendHistory(input, reply string, tools []string) {
	s.mu.Lock()
	defer s.mu.Unlock()
	entry := HistoryEntry{
		ID:        "h_" + time.Now().Format("150405.000"),
		Timestamp: time.Now().UnixMilli(),
		Input:     input,
		Reply:     reply,
		Tools:     tools,
	}
	s.History = append([]HistoryEntry{entry}, s.History...)
	if len(s.History) > 60 {
		s.History = s.History[:60]
	}
	s.saveFile("history.json", s.History)
}

func (s *Store) ClearHistory() {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.History = nil
	s.saveFile("history.json", s.History)
}
