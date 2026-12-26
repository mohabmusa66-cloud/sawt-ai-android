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
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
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
    onOpenReadText: () -> Unit,
    onSpeakText: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    onDismissReadText: () -> Unit,
    onAcceptConsent: () -> Unit,
    onDismissConsent: () -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onEnrollSample: () -> Unit,
    onTestVoiceprint: () -> Unit,
    onClearVoiceprint: () -> Unit,
    onClearChatMemory: () -> Unit,
    onSaveSettings: (
        localMode: Boolean,
        freeAiEnabled: Boolean,
        skipConfirmCallsAndWa: Boolean,
        url: String,
        token: String,
        threshold: Float,
        tts: Boolean
    ) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onTestVoice: () -> Unit,
    onInstallArabicVoice: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onRequestCallPermission: () -> Unit,
    onRequestNotifPermission: () -> Unit,
    onRequestDndPermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestBatteryPermission: () -> Unit,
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
                            Text("ليلي", fontWeight = FontWeight.Bold)
                        }
                    },
                    actions = {
                        IconButton(onClick = onOpenReadText) {
                            Icon(
                                Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "اقري أي جملة",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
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
                        label = { Text("ليلي") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.RecordVoiceOver, contentDescription = null) },
                        label = { Text("بصمتك") }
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
                            TextButton(onClick = onDismissBanner) { Text("تمام") }
                        }
                    }
                }

                when (selectedTab) {
                    0 -> AssistantTab(state, onMicClick, onSendText, onOpenReadText, onOpenReport) { selectedTab = 3 }
                    1 -> VoiceprintTab(state, onEnrollSample, onTestVoiceprint, onClearVoiceprint)
                    2 -> HistoryTab(state, onClearHistory)
                    3 -> SettingsTab(
                        state = state,
                        onSaveSettings = onSaveSettings,
                        onToggleWakeWord = onToggleWakeWord,
                        onTestVoice = onTestVoice,
                        onInstallArabicVoice = onInstallArabicVoice,
                        onClearChatMemory = onClearChatMemory,
                        onRequestMicPermission = onRequestMicPermission,
                        onRequestContactsPermission = onRequestContactsPermission,
                        onRequestCallPermission = onRequestCallPermission,
                        onRequestNotifPermission = onRequestNotifPermission,
                        onRequestDndPermission = onRequestDndPermission,
                        onRequestOverlayPermission = onRequestOverlayPermission,
                        onRequestBatteryPermission = onRequestBatteryPermission,
                        onRequestAssistantRole = onRequestAssistantRole,
                        onOpenPrivacyUrl = onOpenPrivacyUrl,
                        onDeleteAccountAndData = onDeleteAccountAndData
                    )
                }
            }
        }

        if (state.showReadTextDialog) {
            ReadTextDialog(
                onSpeak = onSpeakText,
                onStopSpeaking = onStopSpeaking,
                onDismiss = onDismissReadText
            )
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
    onOpenReadText: () -> Unit,
    onOpenReport: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    val pulseScale by animateFloatAsState(
        targetValue = if (state.isListening) 1f + (state.audioLevel * 0.45f) else 1f,
        label = "micPulse"
    )
    val quickChips = listOf(
        "إزيك يا ليلي؟",
        "قولي نكتة",
        "اقري: صباح الفل عليك يا صاحبي",
        "البطارية كام؟",
        "الساعة كام؟",
        "ولّع الفلاش",
        "اتصل بماما",
        "ابعت لمحمد على الواتس قوله إزيك"
    )
    val missingCount = listOf(
        state.hasMicPermission,
        state.hasContactsPermission,
        state.hasCallPermission,
        state.hasNotifPermission,
        state.hasDndPermission,
        state.hasOverlayPermission
    ).count { !it }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                        imageVector = if (state.isOnline) Icons.Default.CloudDone else Icons.Default.CloudOff,
                        contentDescription = null,
                        tint = if (state.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            when {
                                state.wakeWordEnabled -> "ليلي سامعاك في الخلفية («يا ليلي»)"
                                state.voiceEnrolled -> "بصمة صوتك شغّالة (${state.enrolledSamplesCount} قوالب)"
                                else -> "ليلي جاهزة — دوس ع المايك"
                            },
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            if (state.isOnline) {
                                if (!state.localMode) "أونلاين • متوصلة بسيرفرك الخاص"
                                else if (state.freeAiEnabled) "أونلاين • أوامر فورية + ذكاء مجاني بذاكرة"
                                else "أونلاين • أوامر محلية فقط"
                            } else {
                                "أوفلاين • شغّالة محلي على الموبايل بدون نت"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onOpenReadText) {
                        Text("اقري نص")
                    }
                }
            }

            if (missingCount > 0) {
                Card(
                    onClick = onOpenSettings,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "لسه فيه $missingCount صلاحيات مش مفعّلة — دوس هنا عشان تفتح كل إمكانيات ليلي",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }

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
                            contentDescription = "كلم ليلي",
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
                    "نسبة تطابق صوتك: ${(score * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.lastResponse != null) {
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = onOpenReport) {
                    Icon(Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("بلغ عن الرد ده")
                }
            }
        }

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
                    placeholder = { Text("اكتب لليلي أو قول «اقري: جملتك»...") },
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
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "ابعت")
                }
            }
        }
    }
}

@Composable
private fun VoiceprintTab(
    state: MainUiState,
    onEnrollSample: () -> Unit,
    onTestVoiceprint: () -> Unit,
    onClearVoiceprint: () -> Unit
) {
    val phrases = listOf(
        "يا ليلي، اظبطي المنبه بكرة الساعة سبعة الصبح.",
        "يا ليلي، افتحي الخرائط وشوفيلي أقرب طريق.",
        "أنا صاحب الموبايل وده صوتي اللي هتسمعي كلامه."
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("سجّل بصمة صوتك (محسّنة v2)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "محرك البصمة الجديد بيستخدم 512-FFT + MFCC + Delta + نبرة الصوت (F0) + مقارنة بـ ٣ قوالب مشفّرة جوه موبايلك بس عشان دقة أعلى بكتير.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (state.voiceprintNeedsUpgrade) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "عندك بصمة قديمة من نسخة سابقة — سجّل ٣ جمل تاني عشان تفعّل المحرك الجديد الأدق.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (state.voiceEnrolled) "الحالة: متسجّلة (${state.enrolledSamplesCount} قوالب صوتية)"
                    else "الحالة: لسه متسجلتش (${state.enrollmentSamples.size}/٣ عينات)",
                    fontWeight = FontWeight.SemiBold
                )
                Text(state.enrollmentStatus, style = MaterialTheme.typography.bodySmall)
            }
        }
        val nextPhrase = phrases[state.enrollmentSamples.size.coerceIn(0, phrases.lastIndex)]
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("اقرأ الجملة دي لما تدوس تسجيل:", style = MaterialTheme.typography.labelMedium)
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
            Text(if (state.isListening) "بسجّل صوتك..." else "سجّل العينة (${state.enrollmentSamples.size + 1}/٣)")
        }
        if (state.voiceEnrolled) {
            OutlinedButton(
                onClick = onTestVoiceprint,
                enabled = !state.isListening,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Shield, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("اختبر بصمتك دلوقتي")
            }
            state.voiceTestResult?.let { res ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(res, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
                }
            }
            OutlinedButton(onClick = onClearVoiceprint, modifier = Modifier.fillMaxWidth()) {
                Text("امسح بصمة الصوت")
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
            Text("سجل أوامرك", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (state.history.isNotEmpty()) {
                TextButton(onClick = onClearHistory) { Text("امسح الكل") }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (state.history.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("مفيش أوامر اتعملت لسه.", color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                "${fmt.format(Date(entry.timestampMillis))} • ${entry.riskLevel.arabicLabel()} • ${entry.status}",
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
    onSaveSettings: (
        localMode: Boolean,
        freeAiEnabled: Boolean,
        skipConfirmCallsAndWa: Boolean,
        url: String,
        token: String,
        threshold: Float,
        tts: Boolean
    ) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onTestVoice: () -> Unit,
    onInstallArabicVoice: () -> Unit,
    onClearChatMemory: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onRequestCallPermission: () -> Unit,
    onRequestNotifPermission: () -> Unit,
    onRequestDndPermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestBatteryPermission: () -> Unit,
    onRequestAssistantRole: () -> Unit,
    onOpenPrivacyUrl: () -> Unit,
    onDeleteAccountAndData: () -> Unit
) {
    var localMode by remember(state.localMode) { mutableStateOf(state.localMode) }
    var freeAi by remember(state.freeAiEnabled) { mutableStateOf(state.freeAiEnabled) }
    var skipConfirm by remember(state.skipConfirmCallsAndWa) { mutableStateOf(state.skipConfirmCallsAndWa) }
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
        Text("إعدادات ليلي والصلاحيات", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(12.dp).fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("شغّل «يا ليلي» في الخلفية", fontWeight = FontWeight.Bold)
                    Text(
                        "ليلي هتفضل سامعاك في الخلفية عشان تناديها وتديلها أوامر فوراً.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = state.wakeWordEnabled, onCheckedChange = onToggleWakeWord)
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (state.egyptianTtsReady) "صوت ليلي: مصري (ar-EG) شغّال ✓"
                    else "صوت ليلي: نزّل حزمة الصوت المصري عشان النطق يظبط أوي",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onTestVoice, modifier = Modifier.weight(1f)) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("جرّب صوتها")
                    }
                    OutlinedButton(onClick = onInstallArabicVoice, modifier = Modifier.weight(1f)) {
                        Text("حمّل صوت مصري")
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("كل الصلاحيات (عشان ليلي تعمل كل حاجة)", fontWeight = FontWeight.SemiBold)
                PermissionRow("المايكروفون (عشان تسمعك)", state.hasMicPermission, onRequestMicPermission)
                PermissionRow("الأسماء وجهات الاتصال (للمكالمات والواتس)", state.hasContactsPermission, onRequestContactsPermission)
                PermissionRow("الاتصال المباشر (يتصل علطول)", state.hasCallPermission, onRequestCallPermission)
                PermissionRow("الإشعارات (لخدمة الخلفية)", state.hasNotifPermission, onRequestNotifPermission)
                PermissionRow("الصامت وعدم الإزعاج (DND)", state.hasDndPermission, onRequestDndPermission)
                PermissionRow("الظهور فوق التطبيقات (عشان تفتح بـ يا ليلي)", state.hasOverlayPermission, onRequestOverlayPermission)
                PermissionRow("استثناء توفير البطارية (متتقفلش في الخلفية)", state.ignoresBatteryOptimization, onRequestBatteryPermission)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("الذكاء المجاني أونلاين (تلقائي)", fontWeight = FontWeight.SemiBold)
                Text(
                    "لما يكون فيه نت ترد بذكاء وبذاكرة كلام. ولما النت يفصل تشتغل أوفلاين لوحدها!",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = freeAi, onCheckedChange = { freeAi = it })
        }

        OutlinedButton(onClick = onClearChatMemory, modifier = Modifier.fillMaxWidth()) {
            Text("فضّي ذاكرة المحادثة (ابدأ موضوع جديد)")
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("الاتصال والواتس فوراً بدون تأكيد", fontWeight = FontWeight.SemiBold)
                Text(
                    "ينفّذ المكالمات وفتح شات الواتس علطول من غير ما يسألك.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = skipConfirm, onCheckedChange = { skipConfirm = it })
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("وضع ذكي تلقائي (بدون سيرفرك)", fontWeight = FontWeight.SemiBold)
                Text(
                    "اقفله بس لو عايز توصل بسيرفر Gemini أو Groq الخاص بيك.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = localMode, onCheckedChange = { localMode = it })
        }

        OutlinedButton(onClick = onRequestAssistantRole, modifier = Modifier.fillMaxWidth()) {
            Text("خلي «ليلي» المساعد الافتراضي للموبايل")
        }

        if (!localMode) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("رابط السيرفر (Backend)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text("توكن الحماية (اختياري)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Text("دقة مطابقة بصمة صوتك: ${(threshold * 100).toInt()}%")
        Slider(value = threshold, onValueChange = { threshold = it }, valueRange = 0.55f..0.95f)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("ليلي ترد عليك بالصوت")
            Switch(checked = tts, onCheckedChange = { tts = it })
        }

        Button(
            onClick = { onSaveSettings(localMode, freeAi, skipConfirm, url, token, threshold, tts) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("احفظ الإعدادات")
        }

        OutlinedButton(onClick = onOpenPrivacyUrl, modifier = Modifier.fillMaxWidth()) {
            Text("سياسة الخصوصية")
        }

        Button(
            onClick = { showDeleteConfirm = true },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.DeleteForever, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text("امسح كل البيانات وبصمة الصوت")
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            icon = { Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("متأكد تمسح كل حاجة؟") },
            text = { Text("لو كملت هتمسح بصمة صوتك وسجل الأوامر وكل بياناتك نهائياً.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteAccountAndData()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("أيوه امسح")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("إلغاء") }
            }
        )
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, onRequest: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Warning,
                contentDescription = null,
                tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.bodySmall)
        }
        if (granted) {
            Text("تمام", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        } else {
            TextButton(onClick = onRequest) { Text("فعّل") }
        }
    }
}
