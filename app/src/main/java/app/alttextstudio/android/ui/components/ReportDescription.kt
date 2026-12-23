/*
 * File purpose: Lets a person report a generated description from inside the app.
 * Primary components: ReportReason, buildDescriptionReport, ReportDescriptionDialog.
 * Inputs/outputs: Takes the generated text and its engine label; hands a drafted email to the
 * person's own email app. Nothing is sent by this app, and the photo is never attached.
 */
package app.alttextstudio.android.ui.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.alttextstudio.android.BuildConfig

const val SUPPORT_EMAIL = "luke@lukesteuber.com"

enum class ReportReason(val label: String) {
    OFFENSIVE("Offensive or harmful"),
    INACCURATE("Wrong or misleading"),
    OTHER("Something else"),
}

data class DescriptionReport(val subject: String, val body: String)

/** Builds the email text. Pure so the wording and contents can be tested. */
fun buildDescriptionReport(
    reason: ReportReason,
    description: String,
    engineLabel: String,
    versionName: String,
    versionCode: Int,
    androidRelease: String,
): DescriptionReport = DescriptionReport(
    subject = "Alt Text Intelligence: report a description",
    body = buildString {
        appendLine("Reason: ${reason.label}")
        appendLine("Written by: $engineLabel")
        appendLine("App: Alt Text Intelligence $versionName ($versionCode), Android $androidRelease")
        appendLine()
        appendLine("Description being reported:")
        appendLine(description.trim())
        appendLine()
        appendLine("The photo is not attached. Add anything else you want me to know below this line.")
    },
)

internal fun reportEmailIntent(report: DescriptionReport): Intent =
    Intent(Intent.ACTION_SENDTO).apply {
        data = "mailto:$SUPPORT_EMAIL?subject=${Uri.encode(report.subject)}&body=${Uri.encode(report.body)}".toUri()
        putExtra(Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
        putExtra(Intent.EXTRA_SUBJECT, report.subject)
        putExtra(Intent.EXTRA_TEXT, report.body)
    }

/**
 * Report flow for one generated description. The report is an email the person
 * reviews and sends themselves; if the phone has no email app, the report text
 * is copied so it can be pasted into any message.
 */
@Composable
fun ReportDescriptionDialog(
    description: String,
    engineLabel: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var reason by rememberSaveable { mutableStateOf(ReportReason.OFFENSIVE) }
    var copiedInstead by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report this description") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("What is wrong with it?")
                Column(Modifier.selectableGroup()) {
                    ReportReason.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(
                                    selected = reason == option,
                                    onClick = { reason = option },
                                    role = Role.RadioButton,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RadioButton(selected = reason == option, onClick = null)
                            Text(option.label)
                        }
                    }
                }
                Text(
                    "This opens an email to $SUPPORT_EMAIL with the description text, " +
                        "which engine wrote it, and the app version. The photo is not attached. " +
                        "Nothing is sent until you send the email.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (copiedInstead) {
                    Text(
                        "No email app is set up on this phone. The report was copied instead. " +
                            "Paste it into a message to $SUPPORT_EMAIL.",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val report = buildDescriptionReport(
                        reason = reason,
                        description = description,
                        engineLabel = engineLabel,
                        versionName = BuildConfig.VERSION_NAME,
                        versionCode = BuildConfig.VERSION_CODE,
                        androidRelease = Build.VERSION.RELEASE ?: "unknown",
                    )
                    try {
                        context.startActivity(reportEmailIntent(report))
                        onDismiss()
                    } catch (_: ActivityNotFoundException) {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText("description report", "${report.subject}\n\n${report.body}"),
                        )
                        copiedInstead = true
                    }
                },
            ) { Text("Write email") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(if (copiedInstead) "Done" else "Cancel") }
        },
    )
}
