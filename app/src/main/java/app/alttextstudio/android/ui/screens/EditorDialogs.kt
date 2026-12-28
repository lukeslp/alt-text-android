package app.alttextstudio.android.ui.screens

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
private fun EditorDialog(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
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
internal fun CloudConfirmation(
    remaining: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    EditorDialog("Use cloud?", onDismiss) {
        Text("Send this photo to Dreamer at api.dr.eamer.dev?")
        Text("A new description will replace your draft.")
        Text(if (remaining == 1) "You have one cloud description left today." else
            "You have $remaining cloud descriptions left today.")
        OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cancel") }
        Button(onClick = onConfirm, enabled = remaining > 0, modifier = Modifier.fillMaxWidth()) {
            Text("Use cloud ($remaining left)")
        }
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
