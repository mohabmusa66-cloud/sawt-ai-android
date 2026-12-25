package com.sawtai.agent.agent

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import com.sawtai.agent.model.AgentAction
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

data class ExecutionResult(
    val tool: String,
    val success: Boolean,
    val messageAr: String
)

/**
 * Executes the 12 allowlisted Google-Play-compliant actions via official Android Intents
 * and platform APIs. No AccessibilityService is used anywhere.
 */
class ActionExecutor(private val context: Context) {

    fun executeAll(actions: List<AgentAction>): List<ExecutionResult> =
        actions.map { execute(it) }

    fun execute(action: AgentAction): ExecutionResult {
        return runCatching {
            when (action.tool) {
                "system.set_alarm" -> setAlarm(action)
                "system.set_timer" -> setTimer(action)
                "system.toggle_flashlight" -> toggleFlashlight(action)
                "system.set_volume" -> setVolume(action)
                "system.open_settings_panel" -> openSettingsPanel(action)
                "app.open" -> openApp(action)
                "web.search" -> webSearch(action)
                "maps.navigate" -> navigate(action)
                "calendar.create_event" -> createCalendarEvent(action)
                "phone.dial" -> dialPhone(action)
                "message.compose_whatsapp" -> composeWhatsApp(action)
                "email.compose" -> composeEmail(action)
                else -> ExecutionResult(action.tool, false, "الأداة غير مسموح بها: ${action.tool}")
            }
        }.getOrElse { ex ->
            ExecutionResult(action.tool, false, "تعذر تنفيذ ${action.tool}: ${ex.localizedMessage ?: "خطأ"}")
        }
    }

    private fun launch(intent: Intent, fallbackMsg: String, tool: String, okMsg: String): ExecutionResult {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
            ExecutionResult(tool, true, okMsg)
        } else {
            ExecutionResult(tool, false, fallbackMsg)
        }
    }

    private fun setAlarm(action: AgentAction): ExecutionResult {
        val hour = action.intParam("hour", 7).coerceIn(0, 23)
        val minutes = action.intParam("minutes", 0).coerceIn(0, 59)
        val label = action.stringParam("label", "منبه صوتي")
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minutes)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launch(intent, "لم يتم العثور على تطبيق منبه.", action.tool, "تم ضبط المنبه $hour:%02d".format(minutes))
    }

    private fun setTimer(action: AgentAction): ExecutionResult {
        val seconds = action.intParam("seconds", 60).coerceIn(1, 86400)
        val label = action.stringParam("label", "مؤقت صوتي")
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launch(intent, "لم يتم العثور على تطبيق مؤقت.", action.tool, "تم ضبط مؤقت لمدة $seconds ثانية")
    }

    private fun toggleFlashlight(action: AgentAction): ExecutionResult {
        val enabled = action.boolParam("enabled", true)
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val camId = cameraManager.cameraIdList.firstOrNull { id ->
            val chars = cameraManager.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return ExecutionResult(action.tool, false, "الجهاز لا يحتوي على فلاش متاح.")
        cameraManager.setTorchMode(camId, enabled)
        return ExecutionResult(action.tool, true, if (enabled) "تم تشغيل الفلاش" else "تم إطفاء الفلاش")
    }

    private fun setVolume(action: AgentAction): ExecutionResult {
        val percent = action.intParam("level_percent", 50).coerceIn(0, 100)
        val stream = when (action.stringParam("stream", "media").lowercase()) {
            "ring" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            else -> AudioManager.STREAM_MUSIC
        }
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = audioManager.getStreamMaxVolume(stream)
        val target = (max * percent / 100f).toInt().coerceIn(0, max)
        audioManager.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
        return ExecutionResult(action.tool, true, "تم ضبط مستوى الصوت إلى $percent%")
    }

    private fun openSettingsPanel(action: AgentAction): ExecutionResult {
        val panel = action.stringParam("panel", "wifi").lowercase()
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val actionName = when (panel) {
                "wifi" -> Settings.Panel.ACTION_WIFI
                "internet" -> Settings.Panel.ACTION_INTERNET_CONNECTIVITY
                "volume" -> Settings.Panel.ACTION_VOLUME
                "nfc" -> Settings.Panel.ACTION_NFC
                else -> Settings.ACTION_BLUETOOTH_SETTINGS
            }
            Intent(actionName)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }
        return launch(intent, "تعذر فتح لوحة الإعدادات.", action.tool, "تم فتح لوحة $panel")
    }

    private fun openApp(action: AgentAction): ExecutionResult {
        val rawName = action.stringParam("app_name")
        val canonical = resolveAppAlias(rawName)
        if (canonical == "camera") {
            return launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "تعذر فتح الكاميرا.", action.tool, "تم فتح الكاميرا")
        }
        val pkg = KNOWN_PACKAGES[canonical]
        if (pkg != null) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                return ExecutionResult(action.tool, true, "تم فتح $rawName")
            }
        }
        return ExecutionResult(action.tool, false, "التطبيق غير مثبت أو غير مدرج في قائمة التطبيقات المسموح بها: $rawName")
    }

    private fun webSearch(action: AgentAction): ExecutionResult {
        val query = action.stringParam("query")
        val searchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra(SearchManager.QUERY, query)
        }
        if (searchIntent.resolveActivity(context.packageManager) != null) {
            return launch(searchIntent, "", action.tool, "تم فتح البحث عن: $query")
        }
        val encoded = URLEncoder.encode(query, "UTF-8")
        val browser = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded"))
        return launch(browser, "لم يتم العثور على متصفح.", action.tool, "تم فتح البحث عن: $query")
    }

    private fun navigate(action: AgentAction): ExecutionResult {
        val destination = action.stringParam("destination")
        val encoded = URLEncoder.encode(destination, "UTF-8")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded"))
        return launch(intent, "لم يتم العثور على تطبيق خرائط.", action.tool, "تم فتح الخرائط إلى $destination")
    }

    private fun createCalendarEvent(action: AgentAction): ExecutionResult {
        val title = action.stringParam("title", "موعد")
        val dateStr = normalizeDigits(action.stringParam("date"))
        val hour = action.intParam("hour", 10).coerceIn(0, 23)
        val minutes = action.intParam("minutes", 0).coerceIn(0, 59)
        val duration = action.intParam("duration_minutes", 60).coerceIn(15, 720)
        val date = runCatching { LocalDate.parse(dateStr) }.getOrElse { LocalDate.now() }
        val start = LocalDateTime.of(date, LocalTime.of(hour, minutes))
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val end = start + duration * 60_000L

        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
        }
        return launch(intent, "لم يتم العثور على تطبيق تقويم.", action.tool, "تم تجهيز حدث التقويم: $title")
    }

    private fun dialPhone(action: AgentAction): ExecutionResult {
        val raw = normalizeDigits(action.stringParam("phone_number"))
        val number = raw.filter { it.isDigit() || it == '+' }
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
        return launch(intent, "تعذر فتح شاشة الاتصال.", action.tool, "تم تجهيز الاتصال بـ $number")
    }

    private fun composeWhatsApp(action: AgentAction): ExecutionResult {
        val phone = normalizeDigits(action.stringParam("phone_number")).filter { it.isDigit() }
        val text = URLEncoder.encode(action.stringParam("text"), "UTF-8")
        val url = if (phone.isNotBlank()) "https://wa.me/$phone?text=$text" else "https://wa.me/?text=$text"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        return launch(intent, "تطبيق واتساب أو المتصفح غير متاح.", action.tool, "تم فتح مسودة واتساب")
    }

    private fun composeEmail(action: AgentAction): ExecutionResult {
        val to = action.stringParam("to")
        val subject = action.stringParam("subject")
        val body = action.stringParam("body")
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:${Uri.encode(to)}")
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        return launch(intent, "لم يتم العثور على تطبيق بريد إلكتروني.", action.tool, "تم تجهيز مسودة البريد")
    }

    companion object {
        val KNOWN_PACKAGES: Map<String, String> = mapOf(
            "youtube" to "com.google.android.youtube",
            "whatsapp" to "com.whatsapp",
            "maps" to "com.google.android.apps.maps",
            "chrome" to "com.android.chrome",
            "calculator" to "com.google.android.calculator"
        )

        private val ARABIC_ALIASES: Map<String, String> = mapOf(
            "يوتيوب" to "youtube",
            "اليوتيوب" to "youtube",
            "واتساب" to "whatsapp",
            "واتس" to "whatsapp",
            "الواتساب" to "whatsapp",
            "خرائط" to "maps",
            "الخرائط" to "maps",
            "جوجل ماب" to "maps",
            "كروم" to "chrome",
            "المتصفح" to "chrome",
            "حاسبة" to "calculator",
            "الحاسبة" to "calculator",
            "الآلة الحاسبة" to "calculator",
            "كاميرا" to "camera",
            "الكاميرا" to "camera"
        )

        fun resolveAppAlias(input: String): String {
            val cleaned = input.trim().lowercase()
            return ARABIC_ALIASES[cleaned] ?: cleaned
        }

        fun normalizeDigits(input: String): String {
            val sb = StringBuilder(input.length)
            for (ch in input) {
                sb.append(
                    when (ch) {
                        in '\u0660'..'\u0669' -> ('0' + (ch - '\u0660'))
                        in '\u06F0'..'\u06F9' -> ('0' + (ch - '\u06F0'))
                        else -> ch
                    }
                )
            }
            return sb.toString()
        }
    }
}
