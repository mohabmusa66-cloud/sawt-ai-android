package main

import (
	"bytes"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"regexp"
	"strings"
	"sync"
	"time"
)

type Action struct {
	Tool      string         `json:"tool"`
	Params    map[string]any `json:"params,omitempty"`
	SummaryAr string         `json:"summary_ar,omitempty"`
}

type ParsedCommand struct {
	Provider          string   `json:"provider"`
	ReplyAr           string   `json:"reply_ar"`
	Actions           []Action `json:"actions"`
	NeedsConfirmation bool     `json:"needs_confirmation"`
	Unmatched         bool     `json:"unmatched"`
}

const OfflineFallbackReply = "مفيش نت دلوقتي — قولي أمر عشان أشتغل أوفلاين، زي فتح البرامج أو الصوت أو الساعة أو البطارية أو قفل الشاشة."

var wakeStripRe = regexp.MustCompile(`^(?:يا\s+)?(?:ليلي|ليلى|ليلا|layla)[،,:\s]*`)

func StripWakeWord(text string) string {
	return strings.TrimSpace(wakeStripRe.ReplaceAllString(strings.TrimSpace(text), ""))
}

func TryHandleLearning(raw string, store *Store) (string, bool) {
	clean := StripWakeWord(raw)
	if clean == "" {
		return "", false
	}
	lower := strings.ToLower(clean)

	for _, kw := range []string{"انسي اللي تعرفيه عني", "انسى اللي تعرفيه عني", "امسحي ذاكرتك عني"} {
		if strings.Contains(lower, kw) {
			store.ClearMemory()
			return "تمام، مسحت كل اللي كنت فاكراه عنك — نبدأ من الأول على نضيف.", true
		}
	}

	for _, kw := range []string{"فاكراني", "فاكره اسمي", "فاكرة اسمي", "إيه اللي تعرفيه عني", "ايه اللي تعرفيه عني", "اسمي إيه", "اسمي ايه"} {
		if strings.Contains(lower, kw) {
			name := store.Memory.UserName
			facts := store.Memory.Facts
			switch {
			case name == "" && len(facts) == 0:
				return "لسه ماتعرفناش كفاية! قولي «اسمي كذا» أو «افتكري إني بحب كذا» وأنا هحفظهالك.", true
			case name != "" && len(facts) == 0:
				return fmt.Sprintf("أكيد فاكراك يا %s! بس لسه ماحكيتليش حاجة تانية عنك.", name), true
			case name == "":
				return "فاكرة عنك: " + strings.Join(facts, "، ") + ". قولي اسمك كمان عشان أناديك بيه!", true
			default:
				return fmt.Sprintf("طبعاً فاكراك يا %s! وعارفة عنك: %s.", name, strings.Join(facts, "، ")), true
			}
		}
	}

	for _, kw := range []string{"إيه المهارات", "ايه المهارات", "اتعلمتي إيه", "اتعلمتي ايه", "المهارات اللي عندك"} {
		if strings.Contains(lower, kw) {
			if len(store.Shortcuts) == 0 {
				return "لسه ما علمتنيش مهارات جديدة. جرب تقولي: اتعلمي لما أقول كذا اعمل كذا.", true
			}
			var names []string
			for i, sc := range store.Shortcuts {
				if i >= 5 {
					break
				}
				names = append(names, "«"+sc.TriggerPhrase+"»")
			}
			return fmt.Sprintf("بعرف %d مهارات، منها: %s.", len(store.Shortcuts), strings.Join(names, "، ")), true
		}
	}

	teachRe1 := regexp.MustCompile(`^(?:اتعلمي|احفظي|سجلي|تعلمي)?\s*(?:لما|لو)\s+(?:أقولك|اقولك|أقول|اقول)\s+(.+?)\s+(?:اعمل|اعملي|نفذ|نفذي)\s+(.+)$`)
	teachRe2 := regexp.MustCompile(`^(?:اتعلمي|احفظي|سجلي|تعلمي)?\s*(?:لما|لو)\s+(?:أقولك|اقولك|أقول|اقول)\s+(.+?)\s+((?:قول|قولي|شغل|شغّل|شغلي|افتح|افتحي)\s+.+)$`)
	for _, re := range []*regexp.Regexp{teachRe1, teachRe2} {
		if m := re.FindStringSubmatch(clean); len(m) == 3 {
			trig := strings.Trim(m[1], " \"'«»")
			cmd := strings.Trim(m[2], " \"'«»")
			if len([]rune(trig)) >= 2 && len([]rune(cmd)) >= 2 {
				store.AddShortcut(trig, cmd)
				return fmt.Sprintf("عاش! اتعلمت مهارة جديدة: لما تقولي «%s» هنفّذ «%s».", trig, cmd), true
			}
		}
	}

	nameRe := regexp.MustCompile(`^(?:أنا\s+|انا\s+)?(?:اسمي|ناديني|قوليلي\s+يا|كلميني\s+باسم)\s+([^،,.!?]+)$`)
	if m := nameRe.FindStringSubmatch(clean); len(m) == 2 {
		name := strings.TrimSpace(strings.TrimPrefix(m[1], "يا "))
		if len([]rune(name)) >= 2 && name != "إيه" && name != "ايه" {
			store.SetUserName(name)
			return fmt.Sprintf("يا أهلاً يا %s! حفظت اسمك عندي، ومن دلوقتي هناديك بيه علطول.", name), true
		}
	}

	factRe := regexp.MustCompile(`^(?:افتكري|افتكر|احفظي|احفظ|خدي\s+بالك|سجلي\s+عندك|اعرفي)\s+(?:إني|اني|إن|ان|بإن|بان)?\s*(.+)$`)
	if m := factRe.FindStringSubmatch(clean); len(m) == 2 {
		fact := strings.TrimSpace(m[1])
		if len([]rune(fact)) >= 4 && !strings.HasPrefix(fact, "لما ") && !strings.HasPrefix(fact, "لو ") {
			store.LearnFact(fact)
			return "تمام، حفظتها عندي ومش هنساها: " + fact + ".", true
		}
	}

	likeRe := regexp.MustCompile(`^(?:أنا|انا)\s+(بحب|بكره|بشتغل|عايش في|ساكن في|بدرس|عندي)\s+(.+)$`)
	if likeRe.MatchString(clean) && len([]rune(clean)) <= 90 {
		fact := strings.TrimSpace(strings.TrimPrefix(strings.TrimPrefix(clean, "أنا "), "انا "))
		store.LearnFact(fact)
		return "تمام، حفظتها عندي: " + fact + ".", true
	}

	return "", false
}

var pcAppAliases = []struct {
	alias string
	app   string
}{
	{"واتساب", "whatsapp"},
	{"واتس", "whatsapp"},
	{"whatsapp", "whatsapp"},
	{"تليجرام", "telegram"},
	{"تيليجرام", "telegram"},
	{"telegram", "telegram"},
	{"كروم", "chrome"},
	{"جوجل كروم", "chrome"},
	{"المتصفح", "chrome"},
	{"chrome", "chrome"},
	{"ايدج", "edge"},
	{"إيدج", "edge"},
	{"edge", "edge"},
	{"يوتيوب", "youtube"},
	{"youtube", "youtube"},
	{"فيسبوك", "facebook"},
	{"الفيس", "facebook"},
	{"فيس", "facebook"},
	{"انستجرام", "instagram"},
	{"انستا", "instagram"},
	{"تيك توك", "tiktok"},
	{"الحاسبة", "calculator"},
	{"الآلة الحاسبة", "calculator"},
	{"حاسبة", "calculator"},
	{"calculator", "calculator"},
	{"المفكرة", "notepad"},
	{"النوت باد", "notepad"},
	{"نوت باد", "notepad"},
	{"الملاحظات", "notepad"},
	{"notepad", "notepad"},
	{"الرسام", "paint"},
	{"paint", "paint"},
	{"الملفات", "explorer"},
	{"الكمبيوتر", "explorer"},
	{"ماي كمبيوتر", "explorer"},
	{"explorer", "explorer"},
	{"وورد", "word"},
	{"word", "word"},
	{"اكسل", "excel"},
	{"إكسل", "excel"},
	{"excel", "excel"},
	{"باوربوينت", "powerpoint"},
	{"powerpoint", "powerpoint"},
	{"في اس كود", "vscode"},
	{"vscode", "vscode"},
	{"تيرمنال", "cmd"},
	{"سي ام دي", "cmd"},
	{"cmd", "cmd"},
	{"باورشيل", "powershell"},
	{"powershell", "powershell"},
	{"مدير المهام", "taskmgr"},
	{"task manager", "taskmgr"},
	{"الاعدادات", "settings"},
	{"الإعدادات", "settings"},
	{"الضبط", "settings"},
	{"settings", "settings"},
	{"لوحة التحكم", "control"},
	{"control panel", "control"},
	{"سبوتيفاي", "spotify"},
	{"ديسكورد", "discord"},
	{"زوم", "zoom"},
	{"في ال سي", "vlc"},
	{"vlc", "vlc"},
	{"ستيم", "steam"},
}

func ParseLocalCommand(raw string) ParsedCommand {
	clean := StripWakeWord(raw)
	lower := strings.ToLower(clean)

	// Speak verbatim
	speakRe := regexp.MustCompile(`^(?:اقريلي|اقرئيلي|اقري|اقرا|انطقي|قولي\s*:)\s*[:：]?\s*(.+)$`)
	if m := speakRe.FindStringSubmatch(clean); len(m) == 2 {
		txt := strings.Trim(m[1], " \"'«»")
		if txt != "" {
			return ParsedCommand{
				Provider: "on-device",
				ReplyAr:  txt,
				Actions:  []Action{{Tool: "tts.speak_text", Params: map[string]any{"text": txt}, SummaryAr: "قراءة النص"}},
			}
		}
	}

	// Small talk
	if lower == "ليلي" || lower == "ليلى" || lower == "يا ليلي" {
		return ParsedCommand{Provider: "on-device", ReplyAr: "أيوة يا صاحبي، سامعاك! قولي عايز إيه؟"}
	}
	if containsAny(lower, "ازيك", "إزيك", "عامله ايه", "عاملة إيه", "اخبارك", "أخبارك") && len([]rune(lower)) <= 32 {
		return ParsedCommand{Provider: "on-device", ReplyAr: "أنا تمام وزي الفل! إنت أخبارك إيه؟"}
	}
	if containsAny(lower, "صباح الخير", "صباح الفل") && len([]rune(lower)) <= 28 {
		return ParsedCommand{Provider: "on-device", ReplyAr: "صباح الفل والروقان عليك!"}
	}
	if containsAny(lower, "مساء الخير", "مساء الفل") && len([]rune(lower)) <= 28 {
		return ParsedCommand{Provider: "on-device", ReplyAr: "مساء العسل عليك! تحب نعمل إيه؟"}
	}
	if containsAny(lower, "شكرا", "شكراً", "تسلمي", "متشكر") && len([]rune(lower)) <= 28 {
		return ParsedCommand{Provider: "on-device", ReplyAr: "العفو يا صاحبي، على راسي!"}
	}

	// Chained commands
	chainRe := regexp.MustCompile(`\s+(?:وبعدين|وبعدها|وكمان|ثم)\s+`)
	if !strings.Contains(lower, "يوتيوب") && chainRe.MatchString(clean) {
		parts := chainRe.Split(clean, -1)
		var allActions []Action
		var replies []string
		needsConfirm := false
		for _, p := range parts {
			p = strings.TrimSpace(p)
			if p == "" {
				continue
			}
			sub := parseSingle(p)
			if !sub.Unmatched {
				allActions = append(allActions, sub.Actions...)
				if sub.ReplyAr != "" {
					replies = append(replies, sub.ReplyAr)
				}
				if sub.NeedsConfirmation {
					needsConfirm = true
				}
			}
		}
		if len(allActions) > 0 {
			return ParsedCommand{
				Provider:          "on-device-chain",
				ReplyAr:           strings.Join(replies, " "),
				Actions:           allActions,
				NeedsConfirmation: needsConfirm,
			}
		}
	}

	return parseSingle(clean)
}

func parseSingle(clean string) ParsedCommand {
	lower := strings.ToLower(clean)
	var actions []Action
	var replies []string
	needsConfirm := false

	// Time & Date
	if containsAny(lower, "الساعة كام", "الساعه كام", "الوقت كام", "تاريخ النهاردة", "النهاردة كام", "what time") {
		actions = append(actions, Action{Tool: "pc.get_time", SummaryAr: "معرفة الوقت والتاريخ"})
		replies = append(replies, "ثواني أقولك الساعة كام.")
	}

	// Battery
	if containsAny(lower, "بطارية", "البطارية", "البطاريه", "الشحن", "battery") {
		actions = append(actions, Action{Tool: "pc.get_battery", SummaryAr: "معرفة نسبة البطارية"})
		replies = append(replies, "ثواني أشوفلك البطارية.")
	}

	// Screenshot
	if containsAny(lower, "سكرين شوت", "صورة للشاشة", "صور الشاشة", "لقطة شاشة", "screenshot") {
		actions = append(actions, Action{Tool: "pc.screenshot", SummaryAr: "تصوير الشاشة"})
		replies = append(replies, "حاضر، هاخدلك سكرين شوت.")
	}

	// Lock screen
	if containsAny(lower, "اقفل الشاشة", "اقفل الكمبيوتر", "اعمل لوك", "lock screen", "lock pc") {
		actions = append(actions, Action{Tool: "pc.lock", SummaryAr: "قفل الشاشة"})
		replies = append(replies, "تمام، بقفل الشاشة.")
	}

	// Shutdown / Restart / Sleep (requires confirmation!)
	if containsAny(lower, "اقفل الجهاز", "اطفي الكمبيوتر", "shutdown") {
		actions = append(actions, Action{Tool: "pc.power", Params: map[string]any{"mode": "shutdown"}, SummaryAr: "إيقاف تشغيل الكمبيوتر"})
		replies = append(replies, "متأكد تقفل الجهاز؟ أكدلي بس.")
		needsConfirm = true
	} else if containsAny(lower, "اعمل ريستارت", "اعد تشغيل", "restart") {
		actions = append(actions, Action{Tool: "pc.power", Params: map[string]any{"mode": "restart"}, SummaryAr: "إعادة تشغيل الكمبيوتر"})
		replies = append(replies, "متأكد تعمل ريستارت؟ أكدلي بس.")
		needsConfirm = true
	} else if containsAny(lower, "وضع السكون", "نيم الجهاز", "sleep pc") {
		actions = append(actions, Action{Tool: "pc.power", Params: map[string]any{"mode": "sleep"}, SummaryAr: "وضع السكون"})
		replies = append(replies, "بحط الجهاز في وضع السكون.")
	}

	// Volume
	if containsAny(lower, "علي الصوت", "علّي الصوت", "زود الصوت", "volume up") {
		actions = append(actions, Action{Tool: "pc.volume", Params: map[string]any{"mode": "up"}, SummaryAr: "تعلية الصوت"})
		replies = append(replies, "علّيتلك الصوت.")
	} else if containsAny(lower, "وطي الصوت", "وطّي الصوت", "قلل الصوت", "volume down") {
		actions = append(actions, Action{Tool: "pc.volume", Params: map[string]any{"mode": "down"}, SummaryAr: "توطية الصوت"})
		replies = append(replies, "وطّيتلك الصوت.")
	} else if containsAny(lower, "اكتم الصوت", "كتم الصوت", "اعمل ميوت", "mute") {
		actions = append(actions, Action{Tool: "pc.volume", Params: map[string]any{"mode": "mute"}, SummaryAr: "كتم الصوت"})
		replies = append(replies, "كتمت الصوت.")
	}

	// Media controls
	if len(actions) == 0 {
		switch {
		case containsAny(lower, "وقف الأغنية", "وقّف الأغنية", "وقف الفيديو", "وقف الصوت", "pause"):
			actions = append(actions, Action{Tool: "pc.media", Params: map[string]any{"command": "play_pause"}, SummaryAr: "إيقاف/تشغيل"})
			replies = append(replies, "وقّفتلك التشغيل.")
		case containsAny(lower, "كمل الأغنية", "كمّل الأغنية", "شغل الأغنية", "كمل الفيديو", "resume"):
			actions = append(actions, Action{Tool: "pc.media", Params: map[string]any{"command": "play_pause"}, SummaryAr: "تشغيل"})
			replies = append(replies, "شغّلتلك الصوت.")
		case containsAny(lower, "الأغنية اللي بعدها", "التراك اللي بعده", "اللي بعده", "next"):
			actions = append(actions, Action{Tool: "pc.media", Params: map[string]any{"command": "next"}, SummaryAr: "التالي"})
			replies = append(replies, "نقلتلك للي بعده.")
		case containsAny(lower, "الأغنية اللي فاتت", "التراك اللي فات", "previous"):
			actions = append(actions, Action{Tool: "pc.media", Params: map[string]any{"command": "previous"}, SummaryAr: "السابق"})
			replies = append(replies, "رجعتلك للي قبله.")
		}
	}

	// Windows settings panels
	if len(actions) == 0 {
		var panel string
		var label string
		switch {
		case containsAny(lower, "واي فاي", "الواي فاي", "wifi"):
			panel, label = "wifi", "الواي فاي"
		case containsAny(lower, "بلوتوث", "bluetooth"):
			panel, label = "bluetooth", "البلوتوث"
		case containsAny(lower, "سطوع", "الشاشة", "display"):
			panel, label = "display", "الشاشة"
		case containsAny(lower, "إعدادات الصوت", "اعدادات الصوت"):
			panel, label = "sound", "الصوت"
		case containsAny(lower, "تحديث ويندوز", "windows update"):
			panel, label = "windowsupdate", "تحديثات ويندوز"
		}
		if panel != "" {
			actions = append(actions, Action{Tool: "pc.settings", Params: map[string]any{"panel": panel}, SummaryAr: "فتح إعدادات " + label})
			replies = append(replies, "فتحتلك إعدادات "+label+".")
		}
	}

	// Save note to Desktop
	noteRe := regexp.MustCompile(`^(?:اكتب ملاحظة|اكتبي ملاحظة|سجل ملاحظة|سجلي ملاحظة|ملاحظة)\s*[:：]?\s*(.+)$`)
	if m := noteRe.FindStringSubmatch(clean); len(m) == 2 {
		txt := strings.TrimSpace(m[1])
		actions = append(actions, Action{Tool: "pc.note", Params: map[string]any{"text": txt}, SummaryAr: "حفظ ملاحظة على الديسكتوب"})
		replies = append(replies, "حفظتلك الملاحظة على سطح المكتب.")
	}

	// YouTube search
	if len(actions) == 0 && containsAny(lower, "على يوتيوب", "علي يوتيوب", "في يوتيوب", "يوتيوب", "youtube") &&
		!regexp.MustCompile(`^(افتح|شغل|شغّل)\s+(يوتيوب|اليوتيوب|youtube)$`).MatchString(lower) {
		q := regexp.MustCompile(`(?i)(شغل|شغّل|افتح|ابحث|دور|في يوتيوب|على يوتيوب|علي يوتيوب|يوتيوب|عن|play|on youtube|youtube)`).ReplaceAllString(clean, " ")
		q = strings.TrimSpace(regexp.MustCompile(`\s+`).ReplaceAllString(q, " "))
		if q == "" {
			q = clean
		}
		actions = append(actions, Action{Tool: "web.youtube", Params: map[string]any{"query": q}, SummaryAr: "يوتيوب: " + q})
		replies = append(replies, "بدورلك على «"+q+"» في يوتيوب.")
	}

	// Google web search
	if len(actions) == 0 && containsAny(lower, "ابحث عن", "دور على", "دور علي", "قولي عن", "search for") {
		q := regexp.MustCompile(`(?i)(ابحث عن|دور على|دور علي|قولي عن|search for)`).ReplaceAllString(clean, "")
		q = strings.TrimSpace(q)
		if q != "" {
			actions = append(actions, Action{Tool: "web.search", Params: map[string]any{"query": q}, SummaryAr: "بحث: " + q})
			replies = append(replies, "بدورلك على «"+q+"».")
		}
	}

	// Open Windows app or website
	if len(actions) == 0 && containsAny(lower, "افتح", "شغل", "شغّل", "هات", "open") {
		for _, pair := range pcAppAliases {
			if strings.Contains(lower, pair.alias) {
				actions = append(actions, Action{Tool: "pc.open_app", Params: map[string]any{"app_name": pair.app}, SummaryAr: "فتح " + pair.app})
				replies = append(replies, "فتحتلك "+pair.app+".")
				break
			}
		}
	}

	if len(actions) == 0 && len(replies) == 0 {
		return ParsedCommand{
			Provider:  "on-device",
			ReplyAr:   OfflineFallbackReply,
			Unmatched: true,
		}
	}

	return ParsedCommand{
		Provider:          "on-device",
		ReplyAr:           strings.Join(replies, " "),
		Actions:           actions,
		NeedsConfirmation: needsConfirm,
	}
}

func containsAny(haystack string, needles ...string) bool {
	for _, n := range needles {
		if strings.Contains(haystack, n) {
			return true
		}
	}
	return false
}

// OnlineGPTClient handles always-online GPT understanding + Cairo Egyptian friend chat.
type OnlineGPTClient struct {
	mu      sync.Mutex
	http    *http.Client
	history []map[string]string
}

func NewOnlineGPTClient() *OnlineGPTClient {
	return &OnlineGPTClient{
		http: &http.Client{Timeout: 12 * time.Second},
	}
}

func (c *OnlineGPTClient) ClearMemory() {
	c.mu.Lock()
	defer c.mu.Unlock()
	c.history = nil
}

func (c *OnlineGPTClient) UnderstandAndAct(userMsg, friendCtx, openAIKey string) (ParsedCommand, error) {
	now := time.Now()
	memLine := ""
	if friendCtx != "" {
		memLine = "\nاللي تعرفيه عن صاحبك: " + friendCtx
	}
	sysPrompt := fmt.Sprintf(`أنتي "ليلي"، مساعدة وصديقة مصرية ذكية على كمبيوتر ويندوز — بتتكلمي عامية قاهرية طبيعية ومختصرة جداً (بدون فصحى وبدون مبالغة شعبية).%s
الوقت: %s.
ردّي بـ JSON فقط بدون أي كلام برا الـ JSON:
{"reply": "رد مصري قصير جداً في جملة واحدة (أقصى 22 كلمة)", "actions": [{"tool": "...", "params": {...}, "summary_ar": "..."}]}
لو سؤال أو دردشة خلي "actions": [].
الأدوات المتاحة للكمبيوتر:
- pc.open_app {"app_name": "chrome|edge|whatsapp|telegram|youtube|facebook|instagram|tiktok|calculator|notepad|paint|explorer|word|excel|powerpoint|vscode|cmd|powershell|taskmgr|settings|control|spotify|discord|zoom|vlc|steam"}
- pc.volume {"mode": "up|down|mute"}
- pc.media {"command": "play_pause|next|previous"}
- pc.screenshot {}
- pc.lock {}
- pc.power {"mode": "sleep|restart|shutdown"}
- pc.get_battery {}
- pc.get_time {}
- pc.settings {"panel": "wifi|bluetooth|display|sound|windowsupdate"}
- pc.note {"text": "..."}
- web.youtube {"query": "..."}
- web.search {"query": "..."}
- web.open {"url": "https://..."}
- tts.speak_text {"text": "..."}`, memLine, now.Format("2006-01-02 15:04"))

	c.mu.Lock()
	messages := []map[string]string{{"role": "system", "content": sysPrompt}}
	messages = append(messages, c.history...)
	messages = append(messages, map[string]string{"role": "user", "content": userMsg})
	c.mu.Unlock()

	var raw string
	var err error
	key := strings.TrimSpace(openAIKey)
	if key != "" {
		raw, err = c.callOpenAIDirect(key, messages)
	}
	if key == "" || err != nil {
		raw, err = c.callPollinations(sysPrompt, userMsg, messages)
	}
	if err != nil {
		return ParsedCommand{}, err
	}

	parsed := ParseGPTJSON(raw)
	c.mu.Lock()
	c.history = append(c.history,
		map[string]string{"role": "user", "content": userMsg},
		map[string]string{"role": "assistant", "content": parsed.ReplyAr},
	)
	if len(c.history) > 12 {
		c.history = c.history[len(c.history)-12:]
	}
	c.mu.Unlock()
	return parsed, nil
}

func (c *OnlineGPTClient) callOpenAIDirect(key string, messages []map[string]string) (string, error) {
	payload := map[string]any{
		"model":       "gpt-4o-mini",
		"messages":    messages,
		"temperature": 0.5,
	}
	b, _ := json.Marshal(payload)
	req, _ := http.NewRequest("POST", "https://api.openai.com/v1/chat/completions", bytes.NewReader(b))
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("Authorization", "Bearer "+key)
	resp, err := c.http.Do(req)
	if err != nil {
		return "", err
	}
	defer resp.Body.Close()
	if resp.StatusCode >= 300 {
		return "", fmt.Errorf("HTTP %d", resp.StatusCode)
	}
	var out struct {
		Choices []struct {
			Message struct {
				Content string `json:"content"`
			} `json:"message"`
		} `json:"choices"`
	}
	if err := json.NewDecoder(resp.Body).Decode(&out); err != nil || len(out.Choices) == 0 {
		return "", fmt.Errorf("invalid openai response")
	}
	return strings.TrimSpace(out.Choices[0].Message.Content), nil
}

func (c *OnlineGPTClient) callPollinations(sysPrompt, userMsg string, messages []map[string]string) (string, error) {
	payload := map[string]any{
		"model":    "openai",
		"messages": messages,
		"private":  true,
	}
	b, _ := json.Marshal(payload)
	req, _ := http.NewRequest("POST", "https://text.pollinations.ai/", bytes.NewReader(b))
	req.Header.Set("Content-Type", "application/json")
	resp, err := c.http.Do(req)
	if err == nil && resp.StatusCode < 300 {
		defer resp.Body.Close()
		body, _ := io.ReadAll(resp.Body)
		txt := strings.TrimSpace(string(body))
		if txt != "" {
			return txt, nil
		}
	}
	if resp != nil {
		resp.Body.Close()
	}

	// GET fallback
	prompt := sysPrompt + "\nالمستخدم: " + userMsg
	u := "https://text.pollinations.ai/" + url.QueryEscape(prompt)
	resp2, err2 := c.http.Get(u)
	if err2 != nil {
		return "", err2
	}
	defer resp2.Body.Close()
	if resp2.StatusCode >= 300 {
		return "", fmt.Errorf("HTTP %d", resp2.StatusCode)
	}
	body2, _ := io.ReadAll(resp2.Body)
	txt2 := strings.TrimSpace(string(body2))
	if txt2 == "" {
		return "", fmt.Errorf("empty response")
	}
	return txt2, nil
}

var allowedPCTools = map[string]bool{
	"pc.open_app":   true,
	"pc.volume":     true,
	"pc.media":      true,
	"pc.screenshot": true,
	"pc.lock":       true,
	"pc.power":      true,
	"pc.get_battery": true,
	"pc.get_time":   true,
	"pc.settings":   true,
	"pc.note":       true,
	"web.youtube":   true,
	"web.search":    true,
	"web.open":      true,
	"tts.speak_text": true,
}

func ParseGPTJSON(raw string) ParsedCommand {
	trimmed := strings.TrimSpace(raw)
	start := strings.Index(trimmed, "{")
	end := strings.LastIndex(trimmed, "}")
	if start >= 0 && end > start {
		sub := trimmed[start : end+1]
		var obj struct {
			Reply   string   `json:"reply"`
			Actions []Action `json:"actions"`
		}
		if json.Unmarshal([]byte(sub), &obj) == nil && obj.Reply != "" {
			var filtered []Action
			needsConfirm := false
			for _, a := range obj.Actions {
				if allowedPCTools[a.Tool] {
					filtered = append(filtered, a)
					if a.Tool == "pc.power" {
						if m, _ := a.Params["mode"].(string); m == "shutdown" || m == "restart" {
							needsConfirm = true
						}
					}
				}
			}
			return ParsedCommand{
				Provider:          "gpt-online",
				ReplyAr:           strings.TrimSpace(obj.Reply),
				Actions:           filtered,
				NeedsConfirmation: needsConfirm,
			}
		}
	}
	return ParsedCommand{
		Provider: "gpt-online",
		ReplyAr:  strings.TrimSpace(strings.ReplaceAll(trimmed, "*", "")),
	}
}
