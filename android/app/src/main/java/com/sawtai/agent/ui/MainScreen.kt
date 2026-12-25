package com.sawtai.agent.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    state: MainUiState,
    onMicClick: () -> Unit,
    onStopClick: () -> Unit,
    onSendText: (String) -> Unit,
    onAcceptConsent: () -> Unit,
    onDismissConsent: () -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onEnrollSample: () -> Unit,
    onClearVoiceprint: () -> Unit,
    onSaveSettings: (localMode: Boolean, url: String, token: String, threshold: Float, tts: Boolean) -> Unit,
    onRequestAssistantRole: () -> Unit,
    onOpenPrivacyUrl: () -> Unit,
    onOpenReport: () -> Unit,
    onSubmitReport: (String, String) -> Unit,
    onDismissReport: () -> Unit,
    onClearHistory: () -> Unit,
    onDeleteAccountAndData: () -> Unit,
    onDismissBanner: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("صوت AI", fontWeight = FontWeight.Bold)
                        }
                    },
                    actions = {
                        if (state.isListening || state.isProcessing) {
                            IconButton(onClick = onStopClick) {
                                Icon(
                                    Icons.Default.Stop,
                                    contentDescription = "إيقاف فوري",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.Mic, contentDescription = null) },
                        label = { Text("المساعد") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.RecordVoiceOver, contentDescription = null) },
                        label = { Text("بصمة الصوت") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.History, contentDescription = null) },
                        label = { Text("السجل") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        label = { Text("الإعدادات") }
                    )
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (state.bannerMessage != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                state.bannerMessage,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onDismissBanner) { Text("تم") }
                        }
                    }
                }

                when (selectedTab) {
                    0 -> AssistantTab(state, onMicClick, onSendText, onOpenReport)
                    1 -> VoiceprintTab(state, onEnrollSample, onClearVoiceprint)
                    2 -> HistoryTab(state, onClearHistory)
                    3 -> SettingsTab(
                        state = state,
                        onSaveSettings = onSaveSettings,
                        onRequestAssistantRole = onRequestAssistantRole,
                        onOpenPrivacyUrl = onOpenPrivacyUrl,
                        onDeleteAccountAndData = onDeleteAccountAndData
                    )
                }
            }
        }

        if (state.showConsentDialog) {
            ProminentDisclosureDialog(onAccept = onAcceptConsent, onDismiss = onDismissConsent)
        }
        state.pendingConfirmation?.let { pending ->
            ActionConfirmationDialog(pending = pending, onConfirm = onConfirmPending, onCancel = onCancelPending)
        }
        if (state.reportTarget != null) {
            ReportAiOutputDialog(onSubmit = onSubmitReport, onDismiss = onDismissReport)
        }
    }
}

@Composable
private fun AssistantTab(
    state: MainUiState,
    onMicClick: () -> Unit,
    onSendText: (String) -> Unit,
    onOpenReport: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    val pulseScale by animateFloatAsState(
        targetValue = if (state.isListening) 1f + (state.audioLevel * 0.45f) else 1f,
        label = "micPulse"
    )
    val quickChips = listOf(
        "شغل الفلاش",
        "اضبط منبه الساعة 7 الصبح",
        "افتح لوحة الواي فاي",
        "ابحث عن طقس القاهرة"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Security badge
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.Shield,
                    contentDescription = null,
                    tint = if (state.voiceEnrolled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                )
                Spacer(Modifier.width(8.dp))
                Column {
                    Text(
                        if (state.voiceEnrolled) "بصمة الصوت مفعّلة محلياً" else "بصمة الصوت غير مسجلة بعد",
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        if (state.localMode) "وضع محلي (بدون سيرفر) • جاهز للتجربة فوراً"
                        else "متصل بخادم السحابة (Gemini / Groq)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Center microphone ring & response
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(
                    modifier = Modifier
                        .size(160.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(
                                alpha = if (state.isListening) 0.25f else 0.10f
                            )
                        )
                )
                Button(
                    onClick = onMicClick,
                    shape = CircleShape,
                    modifier = Modifier.size(104.dp),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    if (state.isProcessing) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(36.dp)
                        )
                    } else {
                        Icon(
                            Icons.Default.Mic,
                            contentDescription = "تحدث الآن",
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = state.statusText,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            state.lastVoiceScore?.let { score ->
                Spacer(Modifier.height(6.dp))
                Text(
                    "نسبة تطابق الصوت: ${(score * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.lastResponse != null) {
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = onOpenReport) {
                    Icon(Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("إبلاغ عن هذا الرد")
                }
            }
        }

        // Quick suggestions + text fallback
        Column(modifier = Modifier.fillMaxWidth()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(quickChips) { chip ->
                    AssistChip(onClick = { onSendText(chip) }, label = { Text(chip) })
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("أو اكتب أمرك هنا...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        val txt = inputText
                        inputText = ""
                        onSendText(txt)
                    },
                    enabled = inputText.isNotBlank() && !state.isProcessing
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "إرسال")
                }
            }
        }
    }
}

@Composable
private fun VoiceprintTab(
    state: MainUiState,
    onEnrollSample: () -> Unit,
    onClearVoiceprint: () -> Unit
) {
    val phrases = listOf(
        "يا مساعد، اضبط المنبه بكرة الساعة سبعة الصبح.",
        "افتح الخرائط وشوفلي أقرب طريق دلوقتي.",
        "أنا صاحب الجهاز ودي بصمة صوتي الخاصة."
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("تسجيل بصمة الصوت (محلياً فقط)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "تُحفظ بصمة صوتك مشفّرة داخل Android Keystore على هاتفك فقط ولا تُرسل إلى أي سيرفر. يُستخدم نموذج محلي خفيف في v1 مع إمكانية ترقيته إلى Sherpa-ONNX (ECAPA-TDNN).",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (state.voiceEnrolled) "الحالة: مسجّلة (${state.enrolledSamplesCount} عينات)"
                    else "الحالة: غير مسجّلة (${state.enrollmentSamples.size}/3 عينات)",
                    fontWeight = FontWeight.SemiBold
                )
                Text(state.enrollmentStatus, style = MaterialTheme.typography.bodySmall)
            }
        }
        val nextPhrase = phrases[state.enrollmentSamples.size.coerceIn(0, phrases.lastIndex)]
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("اقرأ العبارة التالية عند الضغط على تسجيل:", style = MaterialTheme.typography.labelMedium)
                Spacer(Modifier.height(6.dp))
                Text("«$nextPhrase»", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            }
        }
        Button(
            onClick = onEnrollSample,
            enabled = !state.isListening,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Mic, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (state.isListening) "جاري التسجيل..." else "تسجيل عينة صوت (${state.enrollmentSamples.size + 1}/3)")
        }
        if (state.voiceEnrolled) {
            OutlinedButton(onClick = onClearVoiceprint, modifier = Modifier.fillMaxWidth()) {
                Text("مسح بصمة الصوت الحالية")
            }
        }
    }
}

@Composable
private fun HistoryTab(
    state: MainUiState,
    onClearHistory: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()) }
    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("سجل الأوامر المحلي", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (state.history.isNotEmpty()) {
                TextButton(onClick = onClearHistory) { Text("مسح الكل") }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (state.history.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("لا توجد أوامر مسجلة حتى الآن.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.history) { entry ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(entry.transcript, fontWeight = FontWeight.SemiBold)
                            Text(entry.replyAr, style = MaterialTheme.typography.bodySmall)
                            if (entry.actionSummaries.isNotEmpty()) {
                                Text(
                                    entry.actionSummaries.joinToString("\n"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(
                                "${fmt.format(Date(entry.timestampMillis))} • خطورة: ${entry.riskLevel.arabicLabel()} • الحالة: ${entry.status}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(
    state: MainUiState,
    onSaveSettings: (localMode: Boolean, url: String, token: String, threshold: Float, tts: Boolean) -> Unit,
    onRequestAssistantRole: () -> Unit,
    onOpenPrivacyUrl: () -> Unit,
    onDeleteAccountAndData: () -> Unit
) {
    var localMode by remember(state.localMode) { mutableStateOf(state.localMode) }
    var url by remember(state.backendUrl) { mutableStateOf(state.backendUrl) }
    var token by remember(state.devAuthToken) { mutableStateOf(state.devAuthToken) }
    var threshold by remember(state.voiceThreshold) { mutableFloatStateOf(state.voiceThreshold) }
    var tts by remember(state.ttsEnabled) { mutableStateOf(state.ttsEnabled) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("الإعدادات والخصوصية", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("الوضع المحلي (بدون سيرفر)", fontWeight = FontWeight.SemiBold)
                Text(
                    "للتجربة الفورية على الموبايل باستخدام STT الجهاز والمحلل المحلي.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = localMode, onCheckedChange = { localMode = it })
        }

        OutlinedButton(onClick = onRequestAssistantRole, modifier = Modifier.fillMaxWidth()) {
            Text("تعيين «صوت AI» كالمساعد الافتراضي للجهاز")
        }

        if (!localMode) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("عنوان Backend Proxy") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text("Dev Bearer Token (اختياري)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Text("حساسية تطابق بصمة الصوت: ${(threshold * 100).toInt()}%")
        Slider(value = threshold, onValueChange = { threshold = it }, valueRange = 0.50f..0.95f)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("نطق الردود صوتياً (TTS)")
            Switch(checked = tts, onCheckedChange = { tts = it })
        }

        Button(
            onClick = { onSaveSettings(localMode, url, token, threshold, tts) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("حفظ الإعدادات")
        }

        OutlinedButton(onClick = onOpenPrivacyUrl, modifier = Modifier.fillMaxWidth()) {
            Text("عرض سياسة الخصوصية")
        }

        Button(
            onClick = { showDeleteConfirm = true },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.DeleteForever, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("حذف الحساب وبصمة الصوت وكل البيانات")
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            icon = { Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("تأكيد حذف كل البيانات") },
            text = { Text("هل أنت متأكد؟ سيتم حذف بصمة صوتك المحلية وسجل الأوامر وإرسال طلب حذف بياناتك للخادم بشكل نهائي.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteAccountAndData()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("نعم، احذف كل شيء")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("إلغاء") }
            }
        )
    }
}
