package com.sawtai.agent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.sawtai.agent.voice.VoiceStylePreset
import com.sawtai.agent.voice.VoiceTutClient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    state: MainUiState,
    onAvatarClick: () -> Unit,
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
    onToggleHandsFree: (Boolean) -> Unit,
    onToggleFloatingAvatar: (Boolean) -> Unit,
    onSelectVoicePreset: (VoiceStylePreset) -> Unit,
    onSelectLocalVoice: (String) -> Unit,
    onRefreshVoices: () -> Unit,
    onSaveOpenAiConfig: (String, String) -> Unit,
    onClearOpenAiKey: () -> Unit,
    onSaveVoiceTutConfig: (Boolean, String, String, String) -> Unit,
    onClearHfToken: () -> Unit,
    onSaveSmartAiKey: (String) -> Unit,
    onClearSmartAiKey: () -> Unit,
    onToggleVoiceprintEnabled: (Boolean) -> Unit,
    onForgetFact: (String) -> Unit,
    onClearFriendMemory: () -> Unit,
    onAddShortcut: (String, String) -> Unit,
    onRemoveShortcut: (String) -> Unit,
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
                            Column {
                                Text("ليلي", fontWeight = FontWeight.Bold)
                                Text(
                                    "v5.0.0 • © 2026 مهاب موسى",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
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
                        if (state.isListening || state.isProcessing || state.isSpeaking) {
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
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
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
                    0 -> AssistantTab(
                        state = state,
                        onAvatarClick = onAvatarClick,
                        onSendText = onSendText,
                        onSpeakText = onSpeakText,
                        onOpenReadText = onOpenReadText,
                        onOpenReport = onOpenReport,
                        onOpenSettings = { selectedTab = 3 }
                    )
                    1 -> VoiceprintTab(state, onEnrollSample, onTestVoiceprint, onToggleVoiceprintEnabled, onClearVoiceprint)
                    2 -> HistoryTab(state, onClearHistory)
                    3 -> SettingsTab(
                        state = state,
                        onToggleHandsFree = onToggleHandsFree,
                        onToggleFloatingAvatar = onToggleFloatingAvatar,
                        onSelectVoicePreset = onSelectVoicePreset,
                        onSelectLocalVoice = onSelectLocalVoice,
                        onRefreshVoices = onRefreshVoices,
                        onSaveOpenAiConfig = onSaveOpenAiConfig,
                        onClearOpenAiKey = onClearOpenAiKey,
                        onSaveVoiceTutConfig = onSaveVoiceTutConfig,
                        onClearHfToken = onClearHfToken,
                        onSaveSmartAiKey = onSaveSmartAiKey,
                        onClearSmartAiKey = onClearSmartAiKey,
                        onForgetFact = onForgetFact,
                        onClearFriendMemory = onClearFriendMemory,
                        onAddShortcut = onAddShortcut,
                        onRemoveShortcut = onRemoveShortcut,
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
    onAvatarClick: () -> Unit,
    onSendText: (String) -> Unit,
    onSpeakText: (String) -> Unit,
    onOpenReadText: () -> Unit,
    onOpenReport: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(state.chatMessages.size) {
        if (state.chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(state.chatMessages.lastIndex)
        }
    }

    val quickChips = listOf(
        "إزيك يا ليلي؟",
        "فاكراني؟",
        "اسمي أحمد",
        "إيه المهارات اللي اتعلمتيها؟",
        "قولي نكتة",
        "اقري: صباح الفل عليك",
        "البطارية كام؟",
        "ولّع الفلاش",
        "داخل أنام"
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
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Compact live status header
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (state.isOnline) Icons.Default.CloudDone else Icons.Default.CloudOff,
                        contentDescription = null,
                        tint = if (state.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            when {
                                state.handsFreeEnabled && !state.handsFreePaused -> "شغّالة تلقائي (بدون ما تدوس مايك)"
                                state.wakeWordEnabled -> "سامعاك في الخلفية («يا ليلي»)"
                                else -> "دوس ع الأفاتار عشان نتكلم"
                            },
                            fontWeight = FontWeight.SemiBold,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            if (state.isOnline) "أونلاين • عامية/شعبي مصري + ذكاء مجاني"
                            else "أوفلاين • أوامر ودردشة محلية بدون نت",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (state.lastResponse != null) {
                        IconButton(onClick = onOpenReport, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Flag, contentDescription = "إبلاغ", modifier = Modifier.size(16.dp))
                        }
                    }
                    TextButton(onClick = onOpenReadText) { Text("اقري") }
                }
            }

            if (missingCount > 0) {
                Card(
                    onClick = onOpenSettings,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "فيه $missingCount صلاحيات ناقصة — دوس هنا عشان تفتح كل إمكانيات ليلي",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }

        // Interactive chat timeline with 1-tap replay button on every Layla reply
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.chatMessages, key = { it.id }) { bubble ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (bubble.fromUser) Arrangement.Start else Arrangement.End
                ) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (bubble.fromUser) MaterialTheme.colorScheme.surfaceVariant
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.padding(horizontal = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                bubble.text,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (!bubble.fromUser) {
                                Spacer(Modifier.width(6.dp))
                                IconButton(
                                    onClick = { onSpeakText(bubble.text) },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = "اقري تاني",
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quick suggestions + text input + animated mini girl avatar docked at bottom!
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(quickChips) { chip ->
                    AssistChip(onClick = { onSendText(chip) }, label = { Text(chip, style = MaterialTheme.typography.labelSmall) })
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text(state.statusText, maxLines = 1) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    trailingIcon = {
                        IconButton(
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
                )
                Spacer(Modifier.width(8.dp))
                // Small animated Layla girl avatar pinned cleanly at bottom corner!
                LaylaAvatar(
                    avatarState = state.avatarState,
                    audioLevel = state.audioLevel,
                    size = 64.dp,
                    onClick = onAvatarClick
                )
            }
        }
    }
}

@Composable
private fun VoiceprintTab(
    state: MainUiState,
    onEnrollSample: () -> Unit,
    onTestVoiceprint: () -> Unit,
    onToggleVoiceprintEnabled: (Boolean) -> Unit,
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
        Text("بصمة صوتك (محسّنة v3)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            "محرك v3 بيفلتر الدوشة (80Hz HPF) ويستخدم 512-FFT + MFCC + Delta + معايرة تلقائية لحد التطابق حسب صوتك الحقيقي عشان مرفضكش بالغلط.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("تفعيل الحماية ببصمة الصوت", fontWeight = FontWeight.SemiBold)
                    Text("لو البصمة بتضايقك في الدوشة تقدر تقفلها مؤقتاً هنا.", style = MaterialTheme.typography.labelSmall)
                }
                Switch(checked = state.voiceprintEnabled, onCheckedChange = onToggleVoiceprintEnabled)
            }
        }
        if (state.voiceprintNeedsUpgrade) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "عندك بصمة قديمة — سجّل ٣ جمل تاني لتفعيل محرك v3 والمعايرة التلقائية الأدق.",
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
                state.calibratedThreshold?.let { cal ->
                    Text(
                        "الحد المعايَر تلقائياً لصوتك: ${(cal * 100).toInt()}% (تقدر تغيّره من الإعدادات)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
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
    onToggleHandsFree: (Boolean) -> Unit,
    onToggleFloatingAvatar: (Boolean) -> Unit,
    onSelectVoicePreset: (VoiceStylePreset) -> Unit,
    onSelectLocalVoice: (String) -> Unit,
    onRefreshVoices: () -> Unit,
    onSaveOpenAiConfig: (String, String) -> Unit,
    onClearOpenAiKey: () -> Unit,
    onSaveVoiceTutConfig: (Boolean, String, String, String) -> Unit,
    onClearHfToken: () -> Unit,
    onSaveSmartAiKey: (String) -> Unit,
    onClearSmartAiKey: () -> Unit,
    onForgetFact: (String) -> Unit,
    onClearFriendMemory: () -> Unit,
    onAddShortcut: (String, String) -> Unit,
    onRemoveShortcut: (String) -> Unit,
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
    var scTrigger by remember { mutableStateOf("") }
    var scCommand by remember { mutableStateOf("") }
    var openAiKeyInput by remember { mutableStateOf("") }
    var selectedOpenAiVoice by remember(state.openAiVoiceName) { mutableStateOf(state.openAiVoiceName) }
    var vtEnabled by remember(state.voiceTutEnabled) { mutableStateOf(state.voiceTutEnabled) }
    var vtSpeaker by remember(state.voiceTutSpeaker) { mutableStateOf(state.voiceTutSpeaker) }
    var vtHfTokenInput by remember { mutableStateOf("") }
    var vtUrlInput by remember(state.voiceTutUrl) { mutableStateOf(state.voiceTutUrl) }
    var smartKeyInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("إعدادات ليلي والصلاحيات", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        // Hands-free & Floating Avatar Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("استماع تلقائي (بدون زرار المايك)", fontWeight = FontWeight.Bold)
                        Text("تسمعك أول ما تفتح التطبيق وتكمل بعد ما ترد.", style = MaterialTheme.typography.labelSmall)
                    }
                    Switch(checked = state.handsFreeEnabled, onCheckedChange = onToggleHandsFree)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("أفاتار ليلي الأنمي العائم فوق التطبيقات", fontWeight = FontWeight.Bold)
                        Text("شخصية أنمي لليلي بتشتغل علطول في مكانها من غير ما تفتح التطبيق.", style = MaterialTheme.typography.labelSmall)
                    }
                    Switch(checked = state.floatingAvatarEnabled, onCheckedChange = onToggleFloatingAvatar)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("شغّل «يا ليلي» في الخلفية", fontWeight = FontWeight.Bold)
                        Text("تناديها حتى وإنت قافل التطبيق (بتنفذ في مكانها فوق الأفاتار).", style = MaterialTheme.typography.labelSmall)
                    }
                    Switch(checked = state.wakeWordEnabled, onCheckedChange = onToggleWakeWord)
                }
            }
        }

        // VoiceTut-TTS Cairo Egyptian Female Voice (Default: Hanan / حنان)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("صوت حنان المصري الطبيعي (VoiceTut-TTS)", fontWeight = FontWeight.Bold)
                        Text(
                            if (vtEnabled) "متفعّل: صوت $vtSpeaker بلهجة قاهرية طبيعية 100%" else "متوقف — هيشتغل بالبديل المحلي",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = vtEnabled, onCheckedChange = { vtEnabled = it })
                }
                if (state.currentVoiceLabel.isNotBlank()) {
                    Text(
                        "الصوت الحالي: ${state.currentVoiceLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(VoiceTutClient.FEMALE_SPEAKERS) { (speakerId, speakerLabel) ->
                        FilterChip(
                            selected = vtSpeaker == speakerId,
                            onClick = { vtSpeaker = speakerId },
                            label = { Text(speakerLabel) }
                        )
                    }
                }
                OutlinedTextField(
                    value = vtHfTokenInput,
                    onValueChange = { vtHfTokenInput = it },
                    label = { Text(if (state.hfTokenSet) "✓ توكن HuggingFace متفعّل (حط واحد جديد للاستبدال)" else "توكن HuggingFace مجاني (hf_...) — اختياري لسرعة أعلى") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = vtUrlInput,
                    onValueChange = { vtUrlInput = it },
                    label = { Text("رابط VoiceTut Space خاص (اختياري)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onSaveVoiceTutConfig(vtEnabled, vtSpeaker, vtHfTokenInput, vtUrlInput)
                            vtHfTokenInput = ""
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("احفظ وجرّب صوت حنان")
                    }
                    if (state.hfTokenSet) {
                        OutlinedButton(onClick = onClearHfToken) {
                            Text("امسح التوكن")
                        }
                    }
                }
            }
        }

        // Smart Cloud AI Brain Card (Groq / Gemini / OpenRouter / OpenAI / Free Fallback)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.12f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("عقل الذكاء السحابي (عامية مصرية بطلاقة)", fontWeight = FontWeight.Bold)
                Text(
                    "المزوّد الحالي: ${state.smartAiProviderLabel}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    if (state.smartAiKeySet) "✓ مفتاح الذكاء متفعّل ومشفّر جوه موبايلك — فهم ورد سريع بالعامية بدون أعطال."
                    else "اختياري بس بيخلي ليلي أذكى وأسرع: حط مفتاح Groq مجاني (gsk_...) أو Gemini (AIza...) أو OpenRouter (sk-or-...) أو OpenAI (sk-...). لو سبته فاضي بتستخدم السيرفر المجاني التلقائي.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = smartKeyInput,
                    onValueChange = { smartKeyInput = it },
                    label = { Text(if (state.smartAiKeySet) "مفتاح ذكاء جديد (للاستبدال)" else "مفتاح الذكاء (gsk_ / AIza / sk-or- / sk-...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onSaveSmartAiKey(smartKeyInput)
                            smartKeyInput = ""
                        },
                        enabled = smartKeyInput.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("احفظ وفعّل الذكاء")
                    }
                    if (state.smartAiKeySet) {
                        OutlinedButton(onClick = onClearSmartAiKey) {
                            Text("امسح")
                        }
                    }
                }
            }
        }

        // OpenAI GPT Neural Female Voice (gpt-4o-mini-tts, stored encrypted)
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.10f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("صوت GPT بديل (اختياري)", fontWeight = FontWeight.Bold)
                Text(
                    if (state.openAiApiKeySet) "✓ مفتاح OpenAI متفعل ومشفّر — شغّال كبديل فوري لو صوت حنان مش متاح ($selectedOpenAiVoice)."
                    else "صوت حنان شغّال افتراضياً! ولو عندك مفتاح OpenAI وعايز صوت GPT بشري احتياطي سريع، ضيفه هنا (بيتحفظ مشفّر جوه موبايلك).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("nova", "shimmer", "coral", "sage", "alloy")) { vName ->
                        FilterChip(
                            selected = selectedOpenAiVoice == vName,
                            onClick = { selectedOpenAiVoice = vName },
                            label = { Text(vName) }
                        )
                    }
                }
                OutlinedTextField(
                    value = openAiKeyInput,
                    onValueChange = { openAiKeyInput = it },
                    label = { Text(if (state.openAiApiKeySet) "مفتاح جديد (اختياري للاستبدال)" else "مفتاح OpenAI API (sk-...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onSaveOpenAiConfig(openAiKeyInput, selectedOpenAiVoice)
                            openAiKeyInput = ""
                        },
                        enabled = openAiKeyInput.isNotBlank() || state.openAiApiKeySet,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (state.openAiApiKeySet) "حدّث وجرّب" else "فعّل صوت GPT")
                    }
                    if (state.openAiApiKeySet) {
                        OutlinedButton(onClick = onClearOpenAiKey) {
                            Text("امسح")
                        }
                    }
                }
            }
        }

        // Egyptian voice style presets & REAL installed Android Arabic Voice Picker
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("أصوات موبايلك المحلية (اختار صوت بنت بنفسك)", fontWeight = FontWeight.SemiBold)
                Text(
                    "الصوت الحالي: ${state.currentVoiceLabel.ifBlank { "افتراضي" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(VoiceStylePreset.entries) { preset ->
                        FilterChip(
                            selected = state.voiceStylePreset == preset,
                            onClick = { onSelectVoicePreset(preset) },
                            label = { Text(preset.labelAr) }
                        )
                    }
                }
                if (state.availableArabicVoices.isEmpty()) {
                    Text(
                        "لسه مفيش أصوات عربية ظاهرة — دوس تحديث أو حمّل صوت مصري من إعدادات Google TTS.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    state.availableArabicVoices.take(8).forEach { voice ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                voice.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (voice.id == state.selectedVoiceId) FontWeight.Bold else FontWeight.Normal,
                                color = if (voice.id == state.selectedVoiceId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { onSelectLocalVoice(voice.id) }) {
                                Text(if (voice.id == state.selectedVoiceId) "مختار ✓" else "جرّب واختار")
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onTestVoice, modifier = Modifier.weight(1f)) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("جرّب صوتها")
                    }
                    OutlinedButton(onClick = onRefreshVoices) {
                        Text("تحديث")
                    }
                    OutlinedButton(onClick = onInstallArabicVoice) {
                        Text("حمّل صوت")
                    }
                }
            }
        }

        // Layla Friendship Memory Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("ذاكرة ليلي عنك (صديقتك)", fontWeight = FontWeight.SemiBold)
                    if (state.userName.isNotBlank() || state.learnedFacts.isNotEmpty()) {
                        TextButton(onClick = onClearFriendMemory) { Text("امسح الكل") }
                    }
                }
                Text(
                    if (state.userName.isNotBlank()) "اسمك: ${state.userName}"
                    else "لسه متعرفش اسمك — قولها بالصوت «اسمي ...»",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                if (state.learnedFacts.isEmpty()) {
                    Text(
                        "جرّب تقولها: «افتكري إني بحب القهوة» أو «أنا بشتغل مهندس» وهتفتكرها دايماً.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    state.learnedFacts.forEach { fact ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("• $fact", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onForgetFact(fact) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "انسى", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        // Custom Egyptian skills / shortcuts manager
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("مهاراتك الخاصة (علّم ليلي بالصوت أو هنا)", fontWeight = FontWeight.SemiBold)
                Text(
                    "مثال بالصوت: «اتعلمي لما أقول رايح الشغل افتح الخرائط لـ مدينة نصر».",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                state.shortcuts.forEach { sc ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("«${sc.triggerPhrase}»", fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodySmall)
                            Text("← ${sc.targetCommand}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onRemoveShortcut(sc.id) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.Delete, contentDescription = "حذف", modifier = Modifier.size(16.dp))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = scTrigger,
                        onValueChange = { scTrigger = it },
                        label = { Text("لما أقول") },
                        singleLine = true,
                        modifier = Modifier.weight(0.45f)
                    )
                    OutlinedTextField(
                        value = scCommand,
                        onValueChange = { scCommand = it },
                        label = { Text("اعمل إيه") },
                        singleLine = true,
                        modifier = Modifier.weight(0.55f)
                    )
                }
                OutlinedButton(
                    onClick = {
                        onAddShortcut(scTrigger, scCommand)
                        scTrigger = ""
                        scCommand = ""
                    },
                    enabled = scTrigger.isNotBlank() && scCommand.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("ضيف المهارة")
                }
            }
        }

        // Complete Permissions Panel
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("كل الصلاحيات (عشان ليلي تعمل كل حاجة)", fontWeight = FontWeight.SemiBold)
                PermissionRow("المايكروفون (عشان تسمعك)", state.hasMicPermission, onRequestMicPermission)
                PermissionRow("الأسماء وجهات الاتصال (للمكالمات والواتس)", state.hasContactsPermission, onRequestContactsPermission)
                PermissionRow("الاتصال المباشر (يتصل علطول)", state.hasCallPermission, onRequestCallPermission)
                PermissionRow("الإشعارات (لخدمة الخلفية)", state.hasNotifPermission, onRequestNotifPermission)
                PermissionRow("الصامت وعدم الإزعاج (DND)", state.hasDndPermission, onRequestDndPermission)
                PermissionRow("الظهور فوق التطبيقات (الأفاتار العائم)", state.hasOverlayPermission, onRequestOverlayPermission)
                PermissionRow("استثناء توفير البطارية (متتقفلش)", state.ignoresBatteryOptimization, onRequestBatteryPermission)
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("الذكاء المجاني أونلاين (تلقائي)", fontWeight = FontWeight.SemiBold)
                Text("أونلاين ترد بذكاء وذاكرة كلام — وأوفلاين تشتغل محلي لوحدها.", style = MaterialTheme.typography.labelSmall)
            }
            Switch(checked = freeAi, onCheckedChange = { freeAi = it })
        }

        OutlinedButton(onClick = onClearChatMemory, modifier = Modifier.fillMaxWidth()) {
            Text("فضّي ذاكرة المحادثة (ابدأ موضوع جديد)")
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("الاتصال والواتس فوراً بدون تأكيد", fontWeight = FontWeight.SemiBold)
                Text("ينفّذ المكالمات وفتح شات الواتس علطول من غير سؤال.", style = MaterialTheme.typography.labelSmall)
            }
            Switch(checked = skipConfirm, onCheckedChange = { skipConfirm = it })
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("وضع ذكي تلقائي (بدون سيرفرك)", fontWeight = FontWeight.SemiBold)
                Text("اقفله بس لو عايز توصل بسيرفر Gemini أو Groq الخاص بيك.", style = MaterialTheme.typography.labelSmall)
            }
            Switch(checked = localMode, onCheckedChange = { localMode = it })
        }

        OutlinedButton(onClick = onRequestAssistantRole, modifier = Modifier.fillMaxWidth()) {
            Text("خلي «ليلي» المساعد الافتراضي للموبايل")
        }

        if (!localMode) {
            OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("رابط السيرفر (Backend)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = token, onValueChange = { token = it }, label = { Text("توكن الحماية (اختياري)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }

        Text("دقة مطابقة بصمة صوتك: ${(threshold * 100).toInt()}%")
        Slider(value = threshold, onValueChange = { threshold = it }, valueRange = 0.55f..0.95f)

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("ليلي ترد عليك بالصوت")
            Switch(checked = tts, onCheckedChange = { tts = it })
        }

        Button(
            onClick = { onSaveSettings(localMode, freeAi, skipConfirm, url, token, threshold, tts) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("احفظ الإعدادات")
        }

        // Copyright & Ownership Card
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("حول التطبيق وحقوق الملكية", fontWeight = FontWeight.Bold)
                Text(
                    "© 2026 مهاب موسى (Mohab Musa) — جميع الحقوق محفوظة",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    "ليلي (Layla AI) v5.0.0",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "صوت حنان المصري الطبيعي: VoiceTut-TTS • Apache-2.0",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        OutlinedButton(onClick = onOpenPrivacyUrl, modifier = Modifier.fillMaxWidth()) { Text("سياسة الخصوصية") }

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
            text = { Text("لو كملت هتمسح بصمة صوتك والسجل والاختصارات وكل بياناتك نهائياً.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteAccountAndData()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("أيوه امسح") }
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
