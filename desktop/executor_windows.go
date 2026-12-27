//go:build windows

package main

import (
	"fmt"
	"net/url"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"syscall"
	"time"
	"unsafe"
)

var (
	user32           = syscall.NewLazyDLL("user32.dll")
	procKeybdEvent   = user32.NewProc("keybd_event")
	procShellExecute = syscall.NewLazyDLL("shell32.dll").NewProc("ShellExecuteW")
)

const (
	vkVolumeMute      = 0xAD
	vkVolumeDown      = 0xAE
	vkVolumeUp        = 0xAF
	vkMediaNextTrack  = 0xB0
	vkMediaPrevTrack  = 0xB1
	vkMediaStop       = 0xB2
	vkMediaPlayPause  = 0xB3
	keyeventfKeyUp    = 0x0002
)

func sendVirtualKey(vk uintptr) {
	procKeybdEvent.Call(vk, 0, 0, 0)
	procKeybdEvent.Call(vk, 0, keyeventfKeyUp, 0)
}

func shellOpen(target string) error {
	verbPtr, _ := syscall.UTF16PtrFromString("open")
	filePtr, _ := syscall.UTF16PtrFromString(target)
	ret, _, _ := procShellExecute.Call(0, uintptr(unsafe.Pointer(verbPtr)), uintptr(unsafe.Pointer(filePtr)), 0, 0, 1)
	if ret <= 32 {
		return exec.Command("cmd", "/c", "start", "", target).Start()
	}
	return nil
}

func ExecuteAction(a Action) (bool, string) {
	strParam := func(k, def string) string {
		if v, ok := a.Params[k].(string); ok && strings.TrimSpace(v) != "" {
			return strings.TrimSpace(v)
		}
		return def
	}

	switch a.Tool {
	case "tts.speak_text":
		return true, strParam("text", "")

	case "pc.get_time":
		now := time.Now()
		h := now.Hour()
		period := "الصبح"
		if h >= 12 && h < 17 {
			period = "الضهر"
		} else if h >= 17 {
			period = "بليل"
		}
		h12 := h % 12
		if h12 == 0 {
			h12 = 12
		}
		return true, fmt.Sprintf("الساعة دلوقتي %d:%02d %s، وتاريخ النهاردة %s.", h12, now.Minute(), period, now.Format("2006-01-02"))

	case "pc.get_battery":
		cmd := exec.Command("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command",
			"(Get-CimInstance Win32_Battery | Select-Object -First 1 EstimatedChargeRemaining,BatteryStatus | ConvertTo-Csv -NoTypeInformation | Select-Object -Skip 1)")
		out, err := cmd.Output()
		if err != nil || strings.TrimSpace(string(out)) == "" {
			return true, "الجهاز متوصل بالكهرباء أو مفيش بطارية لابتوب."
		}
		parts := strings.Split(strings.TrimSpace(string(out)), ",")
		pct := strings.Trim(parts[0], "\" \r\n")
		return true, fmt.Sprintf("نسبة البطارية دلوقتي %s%%.", pct)

	case "pc.volume":
		mode := strings.ToLower(strParam("mode", "up"))
		switch mode {
		case "up":
			for i := 0; i < 4; i++ {
				sendVirtualKey(vkVolumeUp)
			}
			return true, "علّيتلك الصوت."
		case "down":
			for i := 0; i < 4; i++ {
				sendVirtualKey(vkVolumeDown)
			}
			return true, "وطّيتلك الصوت."
		case "mute":
			sendVirtualKey(vkVolumeMute)
			return true, "بدّلت كتم الصوت."
		}
		return true, "ظبطتلك الصوت."

	case "pc.media":
		cmd := strings.ToLower(strParam("command", "play_pause"))
		switch cmd {
		case "next":
			sendVirtualKey(vkMediaNextTrack)
			return true, "نقلتلك للي بعده."
		case "previous", "prev":
			sendVirtualKey(vkMediaPrevTrack)
			return true, "رجعتلك للي قبله."
		case "stop":
			sendVirtualKey(vkMediaStop)
			return true, "وقّفت التشغيل."
		default:
			sendVirtualKey(vkMediaPlayPause)
			return true, "تمام."
		}

	case "pc.screenshot":
		pics, err := os.UserHomeDir()
		if err != nil {
			pics = "."
		}
		dir := filepath.Join(pics, "Pictures", "Layla_Screenshots")
		_ = os.MkdirAll(dir, 0o755)
		file := filepath.Join(dir, "Layla_"+time.Now().Format("20060102_150405")+".png")
		ps := fmt.Sprintf(`Add-Type -AssemblyName System.Windows.Forms,System.Drawing; $b=[System.Windows.Forms.Screen]::PrimaryScreen.Bounds; $bmp=New-Object System.Drawing.Bitmap($b.Width,$b.Height); $g=[System.Drawing.Graphics]::FromImage($bmp); $g.CopyFromScreen($b.Location,[System.Drawing.Point]::Empty,$b.Size); $bmp.Save('%s',[System.Drawing.Imaging.ImageFormat]::Png);`, file)
		if err := exec.Command("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command", ps).Run(); err != nil {
			return false, "معرفتش آخد سكرين شوت."
		}
		return true, "أخدتلك سكرين شوت وحفظتها في الصور."

	case "pc.lock":
		_ = exec.Command("rundll32.exe", "user32.dll,LockWorkStation").Start()
		return true, "قفلتلك الشاشة."

	case "pc.power":
		mode := strings.ToLower(strParam("mode", "sleep"))
		switch mode {
		case "shutdown":
			_ = exec.Command("shutdown", "/s", "/t", "5").Start()
			return true, "الجهاز هيقفل خلال 5 ثواني."
		case "restart":
			_ = exec.Command("shutdown", "/r", "/t", "5").Start()
			return true, "الجهاز هيعمل ريستارت خلال 5 ثواني."
		default:
			_ = exec.Command("rundll32.exe", "powrprof.dll,SetSuspendState", "0,1,0").Start()
			return true, "حطيت الجهاز في وضع السكون."
		}

	case "pc.settings":
		panel := strings.ToLower(strParam("panel", ""))
		uri := "ms-settings:"
		switch panel {
		case "wifi":
			uri = "ms-settings:network-wifi"
		case "bluetooth":
			uri = "ms-settings:bluetooth"
		case "display":
			uri = "ms-settings:display"
		case "sound":
			uri = "ms-settings:sound"
		case "windowsupdate":
			uri = "ms-settings:windowsupdate"
		}
		_ = shellOpen(uri)
		return true, "فتحتلك الإعدادات."

	case "pc.note":
		txt := strParam("text", "")
		home, _ := os.UserHomeDir()
		notePath := filepath.Join(home, "Desktop", "ملاحظات_ليلي.txt")
		line := fmt.Sprintf("[%s] %s\r\n", time.Now().Format("2006-01-02 15:04"), txt)
		f, err := os.OpenFile(notePath, os.O_CREATE|os.O_WRONLY|os.O_APPEND, 0o644)
		if err != nil {
			return false, "معرفتش أحفظ الملاحظة."
		}
		_, _ = f.WriteString(line)
		_ = f.Close()
		return true, "حفظتلك الملاحظة على سطح المكتب."

	case "web.youtube":
		q := url.QueryEscape(strParam("query", ""))
		_ = shellOpen("https://www.youtube.com/results?search_query=" + q)
		return true, "فتحتلك يوتيوب."

	case "web.search":
		q := url.QueryEscape(strParam("query", ""))
		_ = shellOpen("https://www.google.com/search?q=" + q)
		return true, "بدورلك على جوجل."

	case "web.open":
		u := strParam("url", "https://www.google.com")
		_ = shellOpen(u)
		return true, "فتحتلك الموقع."

	case "pc.open_app":
		app := strings.ToLower(strParam("app_name", ""))
		targets := map[string]string{
			"chrome":     "chrome",
			"edge":       "msedge",
			"whatsapp":   "whatsapp:",
			"telegram":   "tg:",
			"youtube":    "https://www.youtube.com",
			"facebook":   "https://www.facebook.com",
			"instagram":  "https://www.instagram.com",
			"tiktok":     "https://www.tiktok.com",
			"calculator": "calc.exe",
			"notepad":    "notepad.exe",
			"paint":      "mspaint.exe",
			"explorer":   "explorer.exe",
			"word":       "winword",
			"excel":      "excel",
			"powerpoint": "powerpnt",
			"vscode":     "code",
			"cmd":        "cmd.exe",
			"powershell": "powershell.exe",
			"taskmgr":    "taskmgr.exe",
			"settings":   "ms-settings:",
			"control":    "control.exe",
			"spotify":    "spotify:",
			"discord":    "discord:",
			"zoom":       "zoommtg:",
			"vlc":        "vlc",
			"steam":      "steam:",
		}
		target, ok := targets[app]
		if !ok {
			target = app
		}
		if err := shellOpen(target); err != nil {
			return false, "ملقيتش برنامج «" + app + "» على الجهاز."
		}
		return true, "فتحتلك " + app + "."
	}

	return false, "الأمر ده مش متاح عندي."
}
