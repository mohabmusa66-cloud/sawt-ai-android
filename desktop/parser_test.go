package main

import (
	"testing"
)

func TestParseLocalPCCommands(t *testing.T) {
	c1 := ParseLocalCommand("يا ليلي افتح الحاسبة")
	if len(c1.Actions) != 1 || c1.Actions[0].Tool != "pc.open_app" {
		t.Fatalf("expected pc.open_app, got %+v", c1)
	}

	c2 := ParseLocalCommand("خد سكرين شوت")
	if len(c2.Actions) != 1 || c2.Actions[0].Tool != "pc.screenshot" {
		t.Fatalf("expected pc.screenshot, got %+v", c2)
	}

	c3 := ParseLocalCommand("اقفل الجهاز")
	if !c3.NeedsConfirmation || len(c3.Actions) != 1 || c3.Actions[0].Tool != "pc.power" {
		t.Fatalf("expected pc.power with confirmation, got %+v", c3)
	}
}

func TestParseLearningAndGPTJSON(t *testing.T) {
	s := &Store{Shortcuts: defaultShortcuts()}
	reply, ok := TryHandleLearning("يا ليلي اسمي مهاب", s)
	if !ok || s.Memory.UserName != "مهاب" || reply == "" {
		t.Fatalf("expected name saved, got ok=%v name=%s", ok, s.Memory.UserName)
	}

	gpt := ParseGPTJSON(`{"reply": "حاضر فتحتلك كروم.", "actions": [{"tool": "pc.open_app", "params": {"app_name": "chrome"}}, {"tool": "bad.tool"}]}`)
	if gpt.ReplyAr != "حاضر فتحتلك كروم." || len(gpt.Actions) != 1 || gpt.Actions[0].Tool != "pc.open_app" {
		t.Fatalf("unexpected GPT JSON parse: %+v", gpt)
	}
}
