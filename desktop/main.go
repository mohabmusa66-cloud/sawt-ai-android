package main

import (
	"bytes"
	"embed"
	"encoding/json"
	"fmt"
	"io"
	"io/fs"
	"net"
	"net/http"
	"os"
	"os/exec"
	"strings"
	"sync/atomic"
	"time"
)

//go:embed assets/*
var embeddedAssets embed.FS

func main() {
	store := NewStore()
	gpt := NewOnlineGPTClient()

	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return
	}
	port := ln.Addr().(*net.TCPAddr).Port
	appURL := fmt.Sprintf("http://127.0.0.1:%d", port)

	var lastPing atomic.Int64
	var seenClient atomic.Bool

	mux := http.NewServeMux()
	subFS, _ := fs.Sub(embeddedAssets, "assets")

	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		if r.URL.Path != "/" {
			http.FileServer(http.FS(subFS)).ServeHTTP(w, r)
			return
		}
		b, _ := embeddedAssets.ReadFile("assets/index.html")
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		_, _ = w.Write(b)
	})

	mux.HandleFunc("/api/ping", func(w http.ResponseWriter, r *http.Request) {
		seenClient.Store(true)
		lastPing.Store(time.Now().Unix())
		w.WriteHeader(http.StatusNoContent)
	})

	mux.HandleFunc("/api/state", func(w http.ResponseWriter, r *http.Request) {
		seenClient.Store(true)
		lastPing.Store(time.Now().Unix())
		writeJSON(w, map[string]any{
			"config": map[string]any{
				"openAiKeySet":   strings.TrimSpace(store.Config.OpenAIKey) != "",
				"openAiVoice":    store.Config.OpenAIVoice,
				"ttsEnabled":     store.Config.TTSEnabled,
				"freeAiEnabled":  store.Config.FreeAIEnabled,
				"handsFree":      store.Config.HandsFree,
				"preferredVoice": store.Config.PreferredVoice,
			},
			"memory":    store.Memory,
			"shortcuts": store.Shortcuts,
			"history":   store.History,
		})
	})

	mux.HandleFunc("/api/command", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost {
			http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
			return
		}
		var req struct {
			Text      string `json:"text"`
			Confirmed bool   `json:"confirmed"`
		}
		if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
			http.Error(w, "bad json", http.StatusBadRequest)
			return
		}
		raw := strings.TrimSpace(req.Text)
		if raw == "" {
			writeJSON(w, map[string]any{"reply": "قولي عايز إيه؟", "online": true})
			return
		}

		// 1. Voice learning / friend memory
		if reply, ok := TryHandleLearning(raw, store); ok {
			store.AppendHistory(raw, reply, []string{"memory.learn"})
			writeJSON(w, map[string]any{"reply": reply, "online": true, "memory": store.Memory, "shortcuts": store.Shortcuts})
			return
		}

		// 2. Custom shortcuts
		expanded := store.MatchShortcut(raw)
		if expanded == "" {
			expanded = raw
		}

		// 3. Fast local PC parser
		parsed := ParseLocalCommand(expanded)
		online := true

		// 4. Always attempt online GPT when unmatched & FreeAIEnabled
		if parsed.Unmatched && store.Config.FreeAIEnabled {
			aiParsed, err := gpt.UnderstandAndAct(StripWakeWord(expanded), store.BuildFriendContext(), store.Config.OpenAIKey)
			if err == nil {
				parsed = aiParsed
				online = true
			} else {
				online = false
			}
		}

		if parsed.NeedsConfirmation && !req.Confirmed {
			writeJSON(w, map[string]any{
				"reply":             parsed.ReplyAr,
				"needsConfirmation": true,
				"pendingText":       raw,
				"online":            online,
			})
			return
		}

		var toolNames []string
		var execMsgs []string
		for _, act := range parsed.Actions {
			toolNames = append(toolNames, act.Tool)
			_, msg := ExecuteAction(act)
			if msg != "" {
				execMsgs = append(execMsgs, msg)
			}
		}

		finalReply := parsed.ReplyAr
		if len(execMsgs) > 0 {
			finalReply = strings.Join(execMsgs, " ")
		}
		store.AppendHistory(raw, finalReply, toolNames)
		writeJSON(w, map[string]any{
			"reply":   finalReply,
			"tools":   toolNames,
			"online":  online,
			"history": store.History,
		})
	})

	mux.HandleFunc("/api/tts", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost {
			http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
			return
		}
		var req struct {
			Text string `json:"text"`
		}
		_ = json.NewDecoder(r.Body).Decode(&req)
		key := strings.TrimSpace(store.Config.OpenAIKey)
		if key == "" || strings.TrimSpace(req.Text) == "" {
			w.WriteHeader(http.StatusNoContent)
			return
		}

		voice := store.Config.OpenAIVoice
		if voice == "" {
			voice = "nova"
		}
		payload, _ := json.Marshal(map[string]any{
			"model":           "gpt-4o-mini-tts",
			"input":           req.Text,
			"voice":           voice,
			"response_format": "mp3",
			"instructions":    "Speak warmly, naturally, and concisely like a friendly young Egyptian woman speaking everyday casual Cairo Egyptian Arabic (not formal Fusha Arabic).",
		})
		httpReq, _ := http.NewRequest("POST", "https://api.openai.com/v1/audio/speech", bytes.NewReader(payload))
		httpReq.Header.Set("Authorization", "Bearer "+key)
		httpReq.Header.Set("Content-Type", "application/json")
		resp, err := (&http.Client{Timeout: 20 * time.Second}).Do(httpReq)
		if err != nil || resp.StatusCode >= 300 {
			if resp != nil {
				resp.Body.Close()
			}
			w.WriteHeader(http.StatusNoContent)
			return
		}
		defer resp.Body.Close()
		w.Header().Set("Content-Type", "audio/mpeg")
		_, _ = io.Copy(w, resp.Body)
	})

	mux.HandleFunc("/api/config", func(w http.ResponseWriter, r *http.Request) {
		var req struct {
			OpenAIKey      string `json:"openAiKey"`
			ClearKey       bool   `json:"clearKey"`
			OpenAIVoice    string `json:"openAiVoice"`
			TTSEnabled     bool   `json:"ttsEnabled"`
			FreeAIEnabled  bool   `json:"freeAiEnabled"`
			HandsFree      bool   `json:"handsFree"`
			PreferredVoice string `json:"preferredVoice"`
		}
		if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
			http.Error(w, "bad json", http.StatusBadRequest)
			return
		}
		cfg := store.Config
		if req.ClearKey {
			cfg.OpenAIKey = ""
		} else if strings.TrimSpace(req.OpenAIKey) != "" {
			cfg.OpenAIKey = strings.TrimSpace(req.OpenAIKey)
		}
		if req.OpenAIVoice != "" {
			cfg.OpenAIVoice = req.OpenAIVoice
		}
		cfg.TTSEnabled = req.TTSEnabled
		cfg.FreeAIEnabled = req.FreeAIEnabled
		cfg.HandsFree = req.HandsFree
		cfg.PreferredVoice = req.PreferredVoice
		store.SaveConfig(cfg)
		writeJSON(w, map[string]any{"ok": true, "openAiKeySet": cfg.OpenAIKey != ""})
	})

	mux.HandleFunc("/api/memory/forget", func(w http.ResponseWriter, r *http.Request) {
		var req struct {
			Fact string `json:"fact"`
		}
		_ = json.NewDecoder(r.Body).Decode(&req)
		store.ForgetFact(req.Fact)
		writeJSON(w, store.Memory)
	})

	mux.HandleFunc("/api/memory/clear", func(w http.ResponseWriter, r *http.Request) {
		store.ClearMemory()
		gpt.ClearMemory()
		writeJSON(w, store.Memory)
	})

	mux.HandleFunc("/api/shortcuts/add", func(w http.ResponseWriter, r *http.Request) {
		var req struct {
			Trigger string `json:"trigger"`
			Command string `json:"command"`
		}
		_ = json.NewDecoder(r.Body).Decode(&req)
		list := store.AddShortcut(req.Trigger, req.Command)
		writeJSON(w, list)
	})

	mux.HandleFunc("/api/shortcuts/remove", func(w http.ResponseWriter, r *http.Request) {
		var req struct {
			ID string `json:"id"`
		}
		_ = json.NewDecoder(r.Body).Decode(&req)
		list := store.RemoveShortcut(req.ID)
		writeJSON(w, list)
	})

	mux.HandleFunc("/api/history/clear", func(w http.ResponseWriter, r *http.Request) {
		store.ClearHistory()
		writeJSON(w, []any{})
	})

	mux.HandleFunc("/api/shutdown", func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusOK)
		go func() {
			time.Sleep(150 * time.Millisecond)
			os.Exit(0)
		}()
	})

	// Auto-exit if user closes the desktop app window
	go func() {
		for {
			time.Sleep(5 * time.Second)
			if seenClient.Load() && time.Now().Unix()-lastPing.Load() > 22 {
				os.Exit(0)
			}
		}
	}()

	go launchDesktopWindow(appURL)
	_ = http.Serve(ln, mux)
}

func launchDesktopWindow(appURL string) {
	// Prefer dedicated Edge / Chrome app-mode window (clean frameless desktop feel)
	candidates := [][]string{
		{"msedge", "--app=" + appURL, "--window-size=470,760"},
		{`C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe`, "--app=" + appURL, "--window-size=470,760"},
		{`C:\Program Files\Microsoft\Edge\Application\msedge.exe`, "--app=" + appURL, "--window-size=470,760"},
		{"chrome", "--app=" + appURL, "--window-size=470,760"},
		{`C:\Program Files\Google\Chrome\Application\chrome.exe`, "--app=" + appURL, "--window-size=470,760"},
	}
	for _, c := range candidates {
		if err := exec.Command(c[0], c[1:]...).Start(); err == nil {
			return
		}
	}
	_ = shellOpen(appURL)
}

func writeJSON(w http.ResponseWriter, v any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	_ = json.NewEncoder(w).Encode(v)
}
