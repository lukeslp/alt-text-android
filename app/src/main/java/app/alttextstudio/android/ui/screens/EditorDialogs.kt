package app.alttextstudio.android.ui.screens

import app.alttextstudio.android.core.pipeline.VisionServer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

// Let the actions scroll with the message. In a short window the buttons alone
// can use all the space an AlertDialog would have left for the warning.
@Composable
internal fun EditorDialog(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth().semantics { paneTitle = title },
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                content()
            }
        }
    }
}

@Composable
internal fun ServerConfirmation(
    server: VisionServer,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    EditorDialog("Send this photo?", onDismiss) {
        Text(server.endpoint.toString())
        Text("Model: ${server.model}")
        Text("This sends a JPEG and description instructions. A new description will replace your draft.")
        Text(when {
            server.loopback -> "Another app on this phone will receive the photo. Only continue if you trust it."
            server.usesKey -> "This server will receive your API key and may charge you."
            else -> "Only continue if you trust this server with your photo."
        })
        OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        Button(onClick = onConfirm, modifier = Modifier.fillMaxWidth()) { Text("Send photo") }
    }
}

@Composable
internal fun ReviewDraft(
    text: String,
    onApply: (() -> Unit)?,
    onCopy: () -> Unit,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit,
) {
    EditorDialog("Last draft", onDismiss) {
        Text("Only the text was kept on this device. Your next edit replaces it.")
        SelectionContainer { Text(text) }
        if (onApply != null) {
            Button(onClick = onApply, modifier = Modifier.fillMaxWidth()) { Text("Use for this photo") }
        }
        OutlinedButton(onClick = onCopy, modifier = Modifier.fillMaxWidth()) { Text("Copy draft") }
        TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Close") }
        TextButton(onClick = onDiscard, modifier = Modifier.fillMaxWidth()) { Text("Discard") }
    }
}
