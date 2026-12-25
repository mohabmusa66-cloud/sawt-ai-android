package com.sawtai.agent

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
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
import com.sawtai.agent.voice.SawtVoiceSessionService

class MainActivity : FragmentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            pendingMicAction?.invoke()
        } else {
            viewModel.showBanner("يجب منح صلاحية الميكروفون لاستخدام الأوامر الصوتية.")
        }
        pendingMicAction = null
    }

    private val roleLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* OS updates default assistant role if user approved */ }

    private var pendingMicAction: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleAssistIntent(intent)

        setContent {
            SawtTheme {
                val state by viewModel.state.collectAsState()
                MainScreen(
                    state = state,
                    onMicClick = { withMicPermission { viewModel.startVoiceCommand() } },
                    onStopClick = viewModel::emergencyStop,
                    onSendText = viewModel::sendTextCommand,
                    onAcceptConsent = viewModel::acceptCloudConsent,
                    onDismissConsent = viewModel::dismissConsentDialog,
                    onConfirmPending = { handleConfirmWithOptionalBiometric() },
                    onCancelPending = viewModel::cancelPendingActions,
                    onEnrollSample = { withMicPermission { viewModel.recordEnrollmentSample() } },
                    onClearVoiceprint = viewModel::clearVoiceprint,
                    onSaveSettings = viewModel::updateSettings,
                    onRequestAssistantRole = ::requestAssistantRole,
                    onOpenPrivacyUrl = {
                        val base = state.backendUrl.trimEnd('/')
                        runCatching {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("$base${BuildConfig.PRIVACY_POLICY_PATH}")))
                        }.onFailure {
                            viewModel.showBanner("تعذر فتح رابط سياسة الخصوصية.")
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAssistIntent(intent)
    }

    private fun handleAssistIntent(intent: Intent?) {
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
                title = "تأكيد إجراء حساس",
                subtitle = "تأكيد الهوية قبل تجهيز الإجراء المطلوب",
                onSuccess = { viewModel.confirmPendingActions() },
                onError = { err -> viewModel.showBanner("لم يتم تأكيد الهوية: $err") }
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

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_ASSISTANT) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_ASSISTANT)
            ) {
                roleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT))
            } else {
                viewModel.showBanner("التطبيق بالفعل هو المساعد الافتراضي أو أن الدور غير متاح على هذا الجهاز.")
            }
        }
    }
}
