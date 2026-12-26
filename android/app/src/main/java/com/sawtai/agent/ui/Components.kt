package com.sawtai.agent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sawtai.agent.model.RiskLevel

@Composable
fun ProminentDisclosureDialog(
    onAccept: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.PrivacyTip, contentDescription = null) },
        title = { Text("خصوصيتك واستخدام الصوت") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "قبل ما تبعت أي أمر للسحابة، دي الحاجات اللي بتحصل بالظبط:",
                    fontWeight = FontWeight.SemiBold
                )
                Text("• بصمة صوتك بتتحفظ مشفّرة جوه موبايلك بس ومبتطلعش بره أبداً.")
                Text("• لما تشغّل أمر صوتي، المقطع بيتبعت مشفّر (TLS) عشان يتفهم ويتحوّل لأمر رسمي آمن.")
                Text("• التطبيق مش بيستخدم AccessibilityService ومبيبيعش بياناتك لأي حد.")
                Text("• الأوامر الحساسة زي الواتس أو الإيميل بتطلب تأكيدك قبل التنفيذ (تقدر تتحكم فيها من الإعدادات).")
            }
        },
        confirmButton = {
            Button(onClick = onAccept) {
                Text("تمام، موافق")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("لأ")
            }
        }
    )
}

@Composable
fun ReadTextDialog(
    onSpeak: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    onDismiss: () -> Unit
) {
    var sentence by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null) },
        title = { Text("خلّي ليلي تقرأ أي جملة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "اكتب أو الصق أي جملة أو فقرة هنا وهقراهالك بصوتي فوراً (شغّال حتى بدون نت!).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = sentence,
                    onValueChange = { sentence = it },
                    label = { Text("اكتب الجملة هنا...") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 6
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (sentence.isNotBlank()) onSpeak(sentence.trim()) },
                enabled = sentence.isNotBlank()
            ) {
                Text("اقري بصوتك")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onStopSpeaking) { Text("وقّفي") }
                TextButton(onClick = onDismiss) { Text("قفل") }
            }
        }
    )
}

@Composable
fun ActionConfirmationDialog(
    pending: PendingConfirmation,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val isHigh = pending.decision.requiresBiometricPrompt
    AlertDialog(
        onDismissRequest = onCancel,
        icon = {
            Icon(
                imageVector = if (isHigh) Icons.Default.Fingerprint else Icons.Default.Security,
                contentDescription = null,
                tint = if (isHigh) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary
            )
        },
        title = {
            Text(if (isHigh) "أكد بالبصمة عشان نكمل" else "متأكد أنفذ الأمر ده؟")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(pending.response.replyAr)
                Spacer(Modifier.height(4.dp))
                pending.decision.allowedActions.forEach { action ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(
                                text = action.summaryAr.ifBlank { action.tool },
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "الأداة: ${action.tool} • درجة الخطورة: ${action.risk.arabicLabel()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = if (isHigh) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                else ButtonDefaults.buttonColors()
            ) {
                Text(if (isHigh) "أكد بالبصمة" else "أيوه نفّذ")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onCancel) {
                Text("إلغاء")
            }
        }
    )
}

@Composable
fun ReportAiOutputDialog(
    onSubmit: (reason: String, details: String) -> Unit,
    onDismiss: () -> Unit
) {
    val reasons = listOf(
        "wrong_action" to "أمر غلط",
        "unsafe_content" to "رد مش آمن",
        "privacy_concern" to "مشكلة خصوصية"
    )
    var selectedReason by remember { mutableStateOf(reasons.first().first) }
    var details by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Flag, contentDescription = null) },
        title = { Text("بلغنا عن مشكلة في الرد") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    reasons.forEach { (key, label) ->
                        FilterChip(
                            selected = selectedReason == key,
                            onClick = { selectedReason = key },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text("اكتبلنا التفاصيل لو حابب") },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 3
                )
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(selectedReason, details) }) {
                Text("ابعت البلاغ")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("قفل")
            }
        }
    )
}

fun RiskLevel.arabicLabel(): String = when (this) {
    RiskLevel.LOW -> "عادي"
    RiskLevel.MEDIUM -> "متوسط"
    RiskLevel.HIGH -> "حساس"
}
