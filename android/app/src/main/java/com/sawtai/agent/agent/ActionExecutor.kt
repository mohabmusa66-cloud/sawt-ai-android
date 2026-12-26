package com.sawtai.agent.agent

import android.Manifest
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.sawtai.agent.model.AgentAction
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

data class ExecutionResult(
    val tool: String,
    val success: Boolean,
    val messageAr: String
)

/**
 * Executes all allowlisted official Android actions with short, natural Cairo Egyptian feedback,
 * contact name resolution, direct ACTION_CALL (when granted), media playback control,
 * and Egyptian WhatsApp number formatting.
 */
class ActionExecutor(private val context: Context) {
    private val contacts = ContactResolver(context)

    fun executeAll(actions: List<AgentAction>): List<ExecutionResult> =
        actions.map { execute(it) }

    fun execute(action: AgentAction): ExecutionResult {
        return runCatching {
            when (action.tool) {
                "system.set_alarm" -> setAlarm(action)
                "system.set_timer" -> setTimer(action)
                "system.toggle_flashlight" -> toggleFlashlight(action)
                "system.set_volume" -> setVolume(action)
                "system.set_ringer_mode" -> setRingerMode(action)
                "system.get_battery" -> getBatteryStatus(action)
                "system.get_time" -> getCurrentTime(action)
                "system.open_settings_panel" -> openSettingsPanel(action)
                "media.control" -> controlMedia(action)
                "tts.speak_text" -> ExecutionResult(action.tool, true, action.stringParam("text"))
                "app.open" -> openApp(action)
                "camera.open" -> openCamera(action)
                "youtube.search" -> searchYouTube(action)
                "web.search" -> webSearch(action)
                "maps.navigate" -> navigate(action)
                "share.text" -> shareText(action)
                "calendar.create_event" -> createCalendarEvent(action)
                "phone.dial" -> callOrDialPhone(action, directIfPermitted = false)
                "phone.call" -> callOrDialPhone(action, directIfPermitted = true)
                "message.compose_sms" -> composeSms(action)
                "message.compose_whatsapp" -> composeWhatsApp(action)
                "email.compose" -> composeEmail(action)
                else -> ExecutionResult(action.tool, false, "الأداة دي مش متاحة عندي.")
            }
        }.getOrElse { ex ->
            ExecutionResult(action.tool, false, "معرفتش أنفذ الأمر ده: ${ex.localizedMessage ?: "حصل خطأ"}")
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
        val label = action.stringParam("label", "منبه")
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minutes)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launch(intent, "مش لاقية تطبيق منبه على الموبايل.", action.tool, "ظبطتلك المنبه على %02d:%02d".format(hour, minutes))
    }

    private fun setTimer(action: AgentAction): ExecutionResult {
        val seconds = action.intParam("seconds", 60).coerceIn(1, 86400)
        val label = action.stringParam("label", "مؤقت")
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launch(intent, "مش لاقية تطبيق مؤقت على الموبايل.", action.tool, "بدأتلك تايمر $seconds ثانية")
    }

    private fun toggleFlashlight(action: AgentAction): ExecutionResult {
        val enabled = action.boolParam("enabled", true)
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val camId = cameraManager.cameraIdList.firstOrNull { id ->
            val chars = cameraManager.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return ExecutionResult(action.tool, false, "مفيش فلاش متاح في الموبايل ده.")
        cameraManager.setTorchMode(camId, enabled)
        return ExecutionResult(action.tool, true, if (enabled) "شغلتلك الفلاش" else "طفيت الفلاش")
    }

    private fun setVolume(action: AgentAction): ExecutionResult {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val stream = when (action.stringParam("stream", "media").lowercase()) {
            "ring" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            else -> AudioManager.STREAM_MUSIC
        }
        val mode = action.stringParam("mode", "").lowercase()
        return when (mode) {
            "up" -> {
                audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                ExecutionResult(action.tool, true, "عليّتلك الصوت شوية")
            }
            "down" -> {
                audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                ExecutionResult(action.tool, true, "وطّيتلك الصوت شوية")
            }
            else -> {
                val percent = action.intParam("level_percent", 50).coerceIn(0, 100)
                val max = audioManager.getStreamMaxVolume(stream)
                val target = (max * percent / 100f).toInt().coerceIn(0, max)
                audioManager.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI)
                ExecutionResult(action.tool, true, "ظبطتلك الصوت على $percent%")
            }
        }
    }

    private fun setRingerMode(action: AgentAction): ExecutionResult {
        val mode = action.stringParam("mode", "normal").lowercase()
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return runCatching {
            when (mode) {
                "silent", "mute" -> {
                    am.ringerMode = AudioManager.RINGER_MODE_SILENT
                    ExecutionResult(action.tool, true, "عملتلك الموبايل صامت")
                }
                "vibrate" -> {
                    am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                    ExecutionResult(action.tool, true, "خليتلك الموبايل على الهزاز")
                }
                else -> {
                    am.ringerMode = AudioManager.RINGER_MODE_NORMAL
                    ExecutionResult(action.tool, true, "رجّعتلك صوت الرنين عادي")
                }
            }
        }.getOrElse {
            val intent = Intent(Settings.ACTION_SOUND_SETTINGS)
            launch(intent, "مش قادرة أغير وضع الصوت دلوقتي.", action.tool, "فتحتلك إعدادات الصوت عشان تعدّله (النظام محتاج إذن عدم الإزعاج)")
        }
    }

    private fun getBatteryStatus(action: AgentAction): ExecutionResult {
        val bm = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bm?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = bm?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = bm?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val msg = if (pct >= 0) {
            if (charging) "البطارية عندك دلوقتي $pct% والموبايل بيشحن"
            else "البطارية عندك دلوقتي $pct% ومش بيشحن"
        } else {
            "مش قادرة أقرا نسبة البطارية دلوقتي"
        }
        return ExecutionResult(action.tool, pct >= 0, msg)
    }

    private fun getCurrentTime(action: AgentAction): ExecutionResult {
        val now = LocalDateTime.now()
        val hour24 = now.hour
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        val period = if (hour24 < 12) "الصبح" else if (hour24 < 17) "الضهر" else "بليل"
        val dayName = now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale("ar", "EG"))
        val msg = "الساعة دلوقتي $hour12 و${"%02d".format(now.minute)} دقيقة $period، والنهاردة $dayName ${now.toLocalDate()}"
        return ExecutionResult(action.tool, true, msg)
    }

    private fun openSettingsPanel(action: AgentAction): ExecutionResult {
        val panel = action.stringParam("panel", "wifi").lowercase()
        val intent = when (panel) {
            "wifi" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_WIFI) else Intent(Settings.ACTION_WIFI_SETTINGS)
            "internet", "data" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY) else Intent(Settings.ACTION_DATA_ROAMING_SETTINGS)
            "volume", "sound" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_VOLUME) else Intent(Settings.ACTION_SOUND_SETTINGS)
            "nfc" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_NFC) else Intent(Settings.ACTION_NFC_SETTINGS)
            "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            "location", "gps" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            "display", "brightness" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            "airplane" -> Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS)
            "battery" -> Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
            else -> Intent(Settings.ACTION_SETTINGS)
        }
        return launch(intent, "معرفتش أفتح الإعدادات دي.", action.tool, "فتحتلك الإعدادات")
    }

    private fun openCamera(action: AgentAction): ExecutionResult {
        val mode = action.stringParam("mode", "photo").lowercase()
        val intent = when (mode) {
            "video" -> Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA)
            "selfie" -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                putExtra("android.intent.extras.CAMERA_FACING", 1)
                putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
                putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
            }
            else -> Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        }
        val label = when (mode) {
            "video" -> "فتحتلك كاميرا الفيديو"
            "selfie" -> "فتحتلك الكاميرا السيلفي"
            else -> "فتحتلك الكاميرا"
        }
        return launch(intent, "معرفتش أفتح الكاميرا.", action.tool, label)
    }

    private fun openApp(action: AgentAction): ExecutionResult {
        val rawName = action.stringParam("app_name")
        val canonical = resolveAppAlias(rawName)
        when (canonical) {
            "camera" -> return openCamera(action)
            "settings" -> return launch(Intent(Settings.ACTION_SETTINGS), "معرفتش أفتح الإعدادات.", action.tool, "فتحتلك الإعدادات")
            "gallery" -> return launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY), "مش لاقية تطبيق الصور.", action.tool, "فتحتلك الصور")
            "contacts" -> return launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CONTACTS), "مش لاقية الأسماء.", action.tool, "فتحتلك جهات الاتصال")
            "messages" -> return launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MESSAGING), "مش لاقية تطبيق الرسائل.", action.tool, "فتحتلك الرسائل")
            "calculator" -> {
                val calcPkg = KNOWN_PACKAGES["calculator"]
                val byPkg = calcPkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
                if (byPkg != null) {
                    byPkg.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(byPkg)
                    return ExecutionResult(action.tool, true, "فتحتلك الآلة الحاسبة")
                }
                return launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALCULATOR), "مش لاقية الآلة الحاسبة.", action.tool, "فتحتلك الآلة الحاسبة")
            }
            "calendar" -> return launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR), "مش لاقية التقويم.", action.tool, "فتحتلك التقويم")
            "phone" -> return launch(Intent(Intent.ACTION_DIAL), "مش لاقية تطبيق الاتصال.", action.tool, "فتحتلك لوحة الاتصال")
        }
        val pkg = KNOWN_PACKAGES[canonical]
        if (pkg != null) {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                return ExecutionResult(action.tool, true, "فتحتلك $rawName")
            }
        }
        // Fallback: try WhatsApp Business if WhatsApp requested
        if (canonical == "whatsapp") {
            val biz = context.packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
            if (biz != null) {
                biz.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(biz)
                return ExecutionResult(action.tool, true, "فتحتلك واتساب بيزنس")
            }
        }
        return ExecutionResult(action.tool, false, "تطبيق «$rawName» مش متثبت أو لسه مش مضاف عندي.")
    }

    private fun searchYouTube(action: AgentAction): ExecutionResult {
        val query = action.stringParam("query")
        val encoded = URLEncoder.encode(query, "UTF-8")
        val ytIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply {
            setPackage("com.google.android.youtube")
        }
        if (ytIntent.resolveActivity(context.packageManager) != null) {
            return launch(ytIntent, "", action.tool, "بفتحلك يوتيوب على: $query")
        }
        val browser = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded"))
        return launch(browser, "مش لاقية يوتيوب أو متصفح.", action.tool, "فتحتلك البحث في يوتيوب عن: $query")
    }

    private fun webSearch(action: AgentAction): ExecutionResult {
        val query = action.stringParam("query")
        val searchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
            putExtra(SearchManager.QUERY, query)
        }
        if (searchIntent.resolveActivity(context.packageManager) != null) {
            return launch(searchIntent, "", action.tool, "بدورلك على: $query")
        }
        val encoded = URLEncoder.encode(query, "UTF-8")
        val browser = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded"))
        return launch(browser, "مش لاقية متصفح على الموبايل.", action.tool, "بدورلك على: $query")
    }

    private fun navigate(action: AgentAction): ExecutionResult {
        val destination = action.stringParam("destination")
        val encoded = URLEncoder.encode(destination, "UTF-8")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded"))
        return launch(intent, "مش لاقية تطبيق خرائط.", action.tool, "فتحتلك الخرائط على $destination")
    }

    private fun shareText(action: AgentAction): ExecutionResult {
        val text = action.stringParam("text")
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(intent, "مشاركة النص")
        return launch(chooser, "معرفتش أفتح نافذة المشاركة.", action.tool, "فتحتلك قايمة المشاركة")
    }

    private fun createCalendarEvent(action: AgentAction): ExecutionResult {
        val title = action.stringParam("title", "معاد")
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
        return launch(intent, "مش لاقية تطبيق تقويم.", action.tool, "جهزتلك معاد في التقويم: $title")
    }

    private fun callOrDialPhone(action: AgentAction, directIfPermitted: Boolean): ExecutionResult {
        var number = normalizeDigits(action.stringParam("phone_number")).filter { it.isDigit() || it == '+' }
        val contactName = action.stringParam("contact_name").trim()
        var displayName = contactName

        if (number.isBlank() && contactName.isNotBlank()) {
            if (!contacts.hasPermission()) {
                return ExecutionResult(
                    action.tool,
                    false,
                    "عشان أتصل بـ «$contactName» لازم تديني صلاحية جهات الاتصال من الإعدادات."
                )
            }
            val matches = contacts.findPhoneMatches(contactName)
            if (matches.isEmpty()) {
                return ExecutionResult(action.tool, false, "مش لاقية حد باسم «$contactName» في جهات الاتصال عندك.")
            }
            number = matches.first().number
            displayName = matches.first().displayName
        }

        if (number.isBlank()) {
            return ExecutionResult(action.tool, false, "قولي رقم الموبايل أو اسم الشخص اللي عايز تكلمه.")
        }

        val hasCallPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
            PackageManager.PERMISSION_GRANTED

        val label = if (displayName.isNotBlank()) "$displayName ($number)" else number
        return if (directIfPermitted && hasCallPermission) {
            val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$number"))
            launch(intent, "معرفتش أتصل بالرقم ده.", action.tool, "بتصلك دلوقتي بـ $label")
        } else {
            val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
            val extra = if (directIfPermitted && !hasCallPermission) " (فعّل صلاحية الاتصال المباشر من الإعدادات عشان يتصل علطول)" else ""
            launch(intent, "معرفتش أفتح شاشة الاتصال.", action.tool, "جهزتلك رقم $label للاتصال$extra")
        }
    }

    private fun composeSms(action: AgentAction): ExecutionResult {
        var number = normalizeDigits(action.stringParam("phone_number")).filter { it.isDigit() || it == '+' }
        val contactName = action.stringParam("contact_name").trim()
        val body = action.stringParam("text")

        if (number.isBlank() && contactName.isNotBlank()) {
            if (!contacts.hasPermission()) {
                return ExecutionResult(action.tool, false, "لازم صلاحية جهات الاتصال عشان ألاقي رقم «$contactName».")
            }
            val matches = contacts.findPhoneMatches(contactName)
            if (matches.isEmpty()) {
                return ExecutionResult(action.tool, false, "مش لاقي «$contactName» في جهات الاتصال.")
            }
            number = matches.first().number
        }
        val uri = if (number.isNotBlank()) Uri.parse("smsto:$number") else Uri.parse("smsto:")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra("sms_body", body)
        }
        return launch(intent, "مش لاقي تطبيق رسائل.", action.tool, "جهزتلك رسالة SMS — دوس إرسال بس")
    }

    private fun composeWhatsApp(action: AgentAction): ExecutionResult {
        var rawNumber = action.stringParam("phone_number")
        val contactName = action.stringParam("contact_name").trim()
        var displayName = contactName

        if (rawNumber.isBlank() && contactName.isNotBlank()) {
            if (!contacts.hasPermission()) {
                return ExecutionResult(
                    action.tool,
                    false,
                    "عشان أبعت لـ «$contactName» على الواتس لازم تديني صلاحية جهات الاتصال من الإعدادات."
                )
            }
            val matches = contacts.findPhoneMatches(contactName)
            if (matches.isEmpty()) {
                return ExecutionResult(action.tool, false, "مش لاقي حد باسم «$contactName» في جهات الاتصال عندك.")
            }
            rawNumber = matches.first().number
            displayName = matches.first().displayName
        }

        val waPhone = ContactResolver.formatForWhatsApp(rawNumber)
        val encodedText = URLEncoder.encode(action.stringParam("text"), "UTF-8")
        val url = if (waPhone.isNotBlank()) {
            "https://wa.me/$waPhone?text=$encodedText"
        } else {
            "https://wa.me/?text=$encodedText"
        }

        val okMsg = if (displayName.isNotBlank()) {
            "فتحتلك شات $displayName على الواتس والرسالة جاهزة — دوس إرسال"
        } else {
            "فتحتلك الواتس والرسالة جاهزة — دوس إرسال"
        }

        // Prefer opening WhatsApp or WhatsApp Business directly instead of Chrome
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            val direct = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                setPackage(pkg)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (direct.resolveActivity(context.packageManager) != null) {
                context.startActivity(direct)
                return ExecutionResult(action.tool, true, okMsg)
            }
        }
        val browserFallback = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        return launch(browserFallback, "الواتساب مش متثبت على الموبايل ده.", action.tool, okMsg)
    }

    private fun composeEmail(action: AgentAction): ExecutionResult {
        var to = action.stringParam("to").trim()
        val contactName = action.stringParam("contact_name").trim()
        if (to.isBlank() && contactName.isNotBlank() && contacts.hasPermission()) {
            to = contacts.findEmail(contactName).orEmpty()
        }
        val subject = action.stringParam("subject")
        val body = action.stringParam("body")
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:${Uri.encode(to)}")
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        return launch(intent, "مش لاقية تطبيق إيميل.", action.tool, "جهزتلك الإيميل.")
    }

    private fun controlMedia(action: AgentAction): ExecutionResult {
        val cmd = action.stringParam("command", "play_pause").lowercase()
        val keyCode = when (cmd) {
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        val msg = when (cmd) {
            "next" -> "نقلتلك للي بعده."
            "previous", "prev" -> "رجعتلك للي قبله."
            "stop", "pause" -> "وقّفت التشغيل."
            "play" -> "شغّلتلك الصوت."
            else -> "تمام."
        }
        return ExecutionResult(action.tool, true, msg)
    }

    companion object {
        val KNOWN_PACKAGES: Map<String, String> = mapOf(
            "youtube" to "com.google.android.youtube",
            "whatsapp" to "com.whatsapp",
            "whatsapp_business" to "com.whatsapp.w4b",
            "telegram" to "org.telegram.messenger",
            "facebook" to "com.facebook.katana",
            "messenger" to "com.facebook.orca",
            "instagram" to "com.instagram.android",
            "tiktok" to "com.zhiliaoapp.musically",
            "maps" to "com.google.android.apps.maps",
            "chrome" to "com.android.chrome",
            "calculator" to "com.google.android.calculator",
            "gmail" to "com.google.android.gm",
            "clock" to "com.google.android.deskclock",
            "playstore" to "com.android.vending",
            "spotify" to "com.spotify.music",
            "anghami" to "com.anghami",
            "shahid" to "net.mbc.shahid",
            "watchit" to "com.watchit.android",
            "instapay" to "com.egyptianbanks.instapay",
            "vodafone" to "com.emeint.android.myservices",
            "orange" to "com.orange.myorange.egypt",
            "etisalat" to "com.etisalat",
            "we" to "com.te.mywe",
            "x" to "com.twitter.android",
            "snapchat" to "com.snapchat.android",
            "netflix" to "com.netflix.mediaclient",
            "amazon" to "com.amazon.mShop.android.shopping",
            "noon" to "com.noon.buyerapp",
            "jumia" to "com.jumia.android",
            "breadfast" to "com.breadfast",
            "notes" to "com.google.android.keep",
            "uber" to "com.ubercab",
            "careem" to "com.careem.acma",
            "talabat" to "com.talabat",
            "indrive" to "sinet.startup.inDriver",
            "files" to "com.google.android.apps.nbu.files",
            "photos" to "com.google.android.apps.photos"
        )

        private val ARABIC_ALIASES: Map<String, String> = mapOf(
            "يوتيوب" to "youtube",
            "اليوتيوب" to "youtube",
            "واتساب" to "whatsapp",
            "واتس" to "whatsapp",
            "الواتساب" to "whatsapp",
            "الواتس" to "whatsapp",
            "واتساب بيزنس" to "whatsapp_business",
            "تليجرام" to "telegram",
            "التليجرام" to "telegram",
            "تيليجرام" to "telegram",
            "فيس" to "facebook",
            "فيسبوك" to "facebook",
            "الفيس" to "facebook",
            "الفيسبوك" to "facebook",
            "ماسنجر" to "messenger",
            "الماسنجر" to "messenger",
            "انستا" to "instagram",
            "انستجرام" to "instagram",
            "الانستا" to "instagram",
            "تيك توك" to "tiktok",
            "التيك توك" to "tiktok",
            "خرائط" to "maps",
            "الخرائط" to "maps",
            "جوجل ماب" to "maps",
            "كروم" to "chrome",
            "المتصفح" to "chrome",
            "حاسبة" to "calculator",
            "الحاسبة" to "calculator",
            "الآلة الحاسبة" to "calculator",
            "الة حاسبة" to "calculator",
            "كاميرا" to "camera",
            "الكاميرا" to "camera",
            "جيميل" to "gmail",
            "الجيميل" to "gmail",
            "الايميل" to "gmail",
            "الساعة" to "clock",
            "ساعة" to "clock",
            "المنبه" to "clock",
            "المتجر" to "playstore",
            "جوجل بلاي" to "playstore",
            "بلاي ستور" to "playstore",
            "سبوتيفاي" to "spotify",
            "انغامي" to "anghami",
            "أنغامي" to "anghami",
            "شاهد" to "shahid",
            "واتش ات" to "watchit",
            "انستا باي" to "instapay",
            "انستاباي" to "instapay",
            "فودافون" to "vodafone",
            "انا فودافون" to "vodafone",
            "اورانج" to "orange",
            "أورانج" to "orange",
            "اتصالات" to "etisalat",
            "وي" to "we",
            "تويتر" to "x",
            "اكس" to "x",
            "سناب" to "snapchat",
            "سناب شات" to "snapchat",
            "نتفليكس" to "netflix",
            "امازون" to "amazon",
            "أمازون" to "amazon",
            "نون" to "noon",
            "جوميا" to "jumia",
            "بريدفاست" to "breadfast",
            "الملاحظات" to "notes",
            "نوتس" to "notes",
            "اوبر" to "uber",
            "أوبر" to "uber",
            "كريم" to "careem",
            "طلبات" to "talabat",
            "اندرايف" to "indrive",
            "إن درايف" to "indrive",
            "الملفات" to "files",
            "الصور" to "photos",
            "الجاليري" to "gallery",
            "المعرض" to "gallery",
            "الاعدادات" to "settings",
            "الإعدادات" to "settings",
            "الضبط" to "settings",
            "الاسماء" to "contacts",
            "الأسماء" to "contacts",
            "جهات الاتصال" to "contacts",
            "الرسائل" to "messages",
            "التقويم" to "calendar",
            "الهاتف" to "phone"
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
