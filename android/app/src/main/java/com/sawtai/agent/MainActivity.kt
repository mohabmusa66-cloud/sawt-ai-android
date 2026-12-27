package com.sawtai.agent

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.sawtai.agent.security.BiometricGate
import com.sawtai.agent.ui.MainScreen
import com.sawtai.agent.ui.MainViewModel
import com.sawtai.agent.ui.theme.SawtTheme
import com.sawtai.agent.voice.LaylaWakeService
import com.sawtai.agent.voice.SawtVoiceSessionService

class MainActivity : FragmentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        if (granted) {
            pendingMicAction?.invoke()
            viewModel.onForegroundChanged(true)
        } else {
            viewModel.showBanner("لازم توافق على صلاحية المايكروفون عشان ليلي تسمعك تلقائي.")
        }
        pendingMicAction = null
    }

    private val contactsPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        viewModel.showBanner(
            if (granted) "تمام! دلوقتي ليلي تقدر تكلم أو تبعت واتس بالاسم."
            else "لو مديتهاش صلاحية الأسماء هتضطر تقول الرقم كامل."
        )
    }

    private val callPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        viewModel.showBanner(
            if (granted) "تمام! دلوقتي ليلي هتتصل علطول من غير ما تدوس اتصال."
            else "لو مديتهاش صلاحية المكالمات هتفتحلك شاشة الاتصال بس."
        )
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        viewModel.showBanner(
            if (granted) "تمام! تقدر تشغّل ليلي في الخلفية دلوقتي."
            else "صلاحية الإشعارات مهمة عشان إشعار ليلي في الخلفية يبان."
        )
    }

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* OS updates default assistant role if approved */ }

    private var pendingMicAction: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleAssistIntent(intent)

        setContent {
            SawtTheme {
                val state by viewModel.state.collectAsState()
                MainScreen(
                    state = state,
                    onAvatarClick = { withMicPermission { viewModel.onAvatarClicked() } },
                    onStopClick = viewModel::emergencyStop,
                    onSendText = viewModel::sendTextCommand,
                    onOpenReadText = viewModel::openReadTextDialog,
                    onSpeakText = viewModel::speakArbitraryText,
                    onStopSpeaking = viewModel::stopSpeakingOnly,
                    onDismissReadText = viewModel::closeReadTextDialog,
                    onAcceptConsent = viewModel::acceptCloudConsent,
                    onDismissConsent = viewModel::dismissConsentDialog,
                    onConfirmPending = { handleConfirmWithOptionalBiometric() },
                    onCancelPending = viewModel::cancelPendingActions,
                    onEnrollSample = { withMicPermission { viewModel.recordEnrollmentSample() } },
                    onTestVoiceprint = { withMicPermission { viewModel.testVoiceprintLive() } },
                    onClearVoiceprint = viewModel::clearVoiceprint,
                    onClearChatMemory = viewModel::clearChatMemory,
                    onToggleHandsFree = { enable ->
                        if (enable) withMicPermission { viewModel.toggleHandsFree(true) }
                        else viewModel.toggleHandsFree(false)
                    },
                    onToggleFloatingAvatar = viewModel::toggleFloatingAvatar,
                    onSelectVoicePreset = viewModel::selectVoicePreset,
                    onSelectLocalVoice = viewModel::selectLocalVoice,
                    onRefreshVoices = viewModel::refreshArabicVoices,
                    onSaveOpenAiConfig = viewModel::saveOpenAiVoiceConfig,
                    onClearOpenAiKey = viewModel::clearOpenAiApiKey,
                    onSaveVoiceTutConfig = viewModel::saveVoiceTutConfig,
                    onClearHfToken = viewModel::clearHfToken,
                    onSaveSmartAiKey = viewModel::saveSmartAiKey,
                    onClearSmartAiKey = viewModel::clearSmartAiKey,
                    onToggleVoiceprintEnabled = viewModel::toggleVoiceprintEnabled,
                    onForgetFact = viewModel::forgetFact,
                    onClearFriendMemory = viewModel::clearFriendMemory,
                    onAddShortcut = viewModel::addShortcut,
                    onRemoveShortcut = viewModel::removeShortcut,
                    onSaveSettings = viewModel::updateSettings,
                    onToggleWakeWord = { enable ->
                        if (enable) withMicPermission { viewModel.toggleWakeWordService(true) }
                        else viewModel.toggleWakeWordService(false)
                    },
                    onTestVoice = { viewModel.testLaylaVoice() },
                    onInstallArabicVoice = ::openInstallTtsData,
                    onRequestMicPermission = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    onRequestContactsPermission = { contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS) },
                    onRequestCallPermission = { callPermissionLauncher.launch(Manifest.permission.CALL_PHONE) },
                    onRequestNotifPermission = ::requestNotificationsPermission,
                    onRequestDndPermission = ::requestDndPermission,
                    onRequestOverlayPermission = ::requestOverlayPermission,
                    onRequestBatteryPermission = ::requestBatteryExemption,
                    onRequestAssistantRole = ::requestAssistantRole,
                    onOpenPrivacyUrl = {
                        val base = state.backendUrl.trimEnd('/')
                        runCatching {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$base${BuildConfig.PRIVACY_POLICY_PATH}")))
                        }.onFailure {
                            viewModel.showBanner("معرفتش أفتح رابط سياسة الخصوصية.")
                        }
                    },
                    onOpenReport = {
                        state.lastResponse?.let { viewModel.openReportDialog(it) }
                    },
                    onSubmitReport = viewModel::submitReport,
                    onDismissReport = viewModel::closeReportDialog,
                    onClearHistory = viewModel::clearHistory,
                    onDeleteAccountAndData = viewModel::deleteAllDataAndAccount,
                    onDismissBanner = viewModel::clearBanner
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.onForegroundChanged(true)
    }

    override fun onPause() {
        super.onPause()
        viewModel.onForegroundChanged(false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAssistIntent(intent)
    }

    private fun handleAssistIntent(intent: Intent?) {
        val wakeCmd = intent?.getStringExtra(LaylaWakeService.EXTRA_WAKE_COMMAND)
        if (!wakeCmd.isNullOrBlank()) {
            intent.removeExtra(LaylaWakeService.EXTRA_WAKE_COMMAND)
            viewModel.sendTextCommand(wakeCmd)
            return
        }
        if (intent?.getBooleanExtra(SawtVoiceSessionService.EXTRA_START_LISTENING, false) == true) {
            intent.removeExtra(SawtVoiceSessionService.EXTRA_START_LISTENING)
            withMicPermission { viewModel.startVoiceCommand() }
        }
    }

    private fun handleConfirmWithOptionalBiometric() {
        val pending = viewModel.state.value.pendingConfirmation ?: return
        if (pending.decision.requiresBiometricPrompt && BiometricGate.canAuthenticate(this)) {
            BiometricGate.authenticate(
                activity = this,
                title = "أكد بالبصمة",
                subtitle = "عشان ليلي تتأكد إنك انت اللي طلبت الأمر ده",
                onSuccess = { viewModel.confirmPendingActions() },
                onError = { err -> viewModel.showBanner("ماتأكدناش من البصمة: $err") }
            )
        } else {
            viewModel.confirmPendingActions()
        }
    }

    private fun withMicPermission(action: () -> Unit) {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            action()
        } else {
            pendingMicAction = action
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun requestNotificationsPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.refreshPermissions()
        }
    }

    private fun requestDndPermission() {
        runCatching {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }.onFailure {
            viewModel.showBanner("معرفتش أفتح إعدادات عدم الإزعاج على موبايلك.")
        }
    }

    private fun requestOverlayPermission() {
        runCatching {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }.onFailure {
            viewModel.showBanner("معرفتش أفتح إعدادات الظهور فوق التطبيقات.")
        }
    }

    @SuppressLint("BatteryLife")
    private fun requestBatteryExemption() {
        runCatching {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }

    private fun openInstallTtsData() {
        runCatching {
            startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
        }.onFailure {
            viewModel.showBanner("افتح إعدادات الموبايل ← Text-to-Speech ← وحمّل حزمة العربية (مصر).")
        }
    }

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)
            ) {
                roleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
            } else {
                viewModel.showBanner("«ليلي» فعلاً المساعد الافتراضي أو الخاصية دي مش متاحة هنا.")
            }
        }
    }
}
