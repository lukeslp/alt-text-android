package app.alttextstudio.android.ui.screens

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import app.alttextstudio.android.core.pipeline.VisionServer
import app.alttextstudio.android.data.VisionServerStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ServerSettings(store: VisionServerStore, onDone: (() -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    var saved by remember { mutableStateOf<VisionServer?>(null) }
    var address by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    // Never save user credentials in a Compose state bundle or prefill a saved key.
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(true) }
    var notice by remember { mutableStateOf("") }
    var unreadable by remember { mutableStateOf(false) }
    fun show(server: VisionServer?) {
        saved = server
        address = server?.endpoint?.toString().orEmpty()
        model = server?.model.orEmpty()
        token = ""
        unreadable = false
    }
    LaunchedEffect(store) {
        val result = withContext(Dispatchers.IO) { runCatching { store.load() } }
        show(result.getOrNull())
        unreadable = result.isFailure
        if (unreadable) notice = "Couldn’t unlock this connection. Enter it again or remove it."
        busy = false
    }
    fun update(server: VisionServer?) {
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { if (server == null) store.forget() else store.save(server) }
            }
            busy = false
            if (result.isSuccess) {
                show(server)
                notice = if (server == null) "Server removed." else "Server saved. Tap My server below a photo to use it."
                onDone?.invoke()
            } else notice = "Couldn’t update the saved server. Try again."
        }
    }
    Text("Use a vision model with an OpenAI-compatible Chat Completions API. Enter the provider’s base URL and your own key, or run a server on this phone.")
    Text("Only use a server you trust. You’ll confirm each photo. Your provider may charge you.", style = MaterialTheme.typography.bodySmall)
    OutlinedButton(enabled = !busy, onClick = {
        address = "http://127.0.0.1:11434/v1"
        token = ""
        notice = "Enter the model ID from the server running on this phone."
    }) { Text("Use a server on this phone") }
    OutlinedTextField(address, {
        if (it != address) token = ""
        address = it
        notice = ""
    }, label = { Text("Server URL") }, placeholder = { Text("https://example.org/v1") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), singleLine = true,
        enabled = !busy, modifier = Modifier.fillMaxWidth())
    OutlinedTextField(model, { model = it; notice = "" }, label = { Text("Vision model ID") },
        singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
    val keepKey = saved?.usesKey == true && saved?.endpoint?.toString() == address
    if (!address.startsWith("http://127.0.0.1:")) {
        OutlinedTextField(token, { token = it; notice = "" }, label = { Text("API key (optional)") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            singleLine = true, enabled = !busy, modifier = Modifier.fillMaxWidth())
        Text(if (keepKey) "Leave blank to keep this server’s saved key. Remove server to erase it."
             else "Keys are encrypted on this phone. Changing the URL clears the key field.",
             style = MaterialTheme.typography.bodySmall)
    }
    if (notice.isNotEmpty()) Text(notice, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    Button(onClick = {
        try {
            val key = if (keepKey && token.isBlank()) saved!!.token else token
            update(VisionServer.create(address, model, key))
        } catch (e: IllegalArgumentException) {
            notice = e.message ?: "Check the server details."
        }
    }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Save server") }
    if (saved != null || unreadable) {
        OutlinedButton(onClick = { update(null) }, enabled = !busy,
            modifier = Modifier.fillMaxWidth()) { Text("Remove server and key") }
    }
}
