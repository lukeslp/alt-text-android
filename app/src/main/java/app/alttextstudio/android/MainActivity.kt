package app.alttextstudio.android

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import app.alttextstudio.android.ui.AltTextRoot
import app.alttextstudio.android.ui.theme.AltTextTheme

class MainActivity : ComponentActivity() {
    private val sharedImageBytes = mutableStateOf<ByteArray?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A recreated activity retains its editor draft. Replaying the launch
        // share would replace edits and generate a duplicate history entry.
        if (savedInstanceState == null) handleShareIntent(intent)
        setContent {
            AltTextTheme {
                AltTextRoot(
                    app = application as AltTextApp,
                    pendingSharedImage = sharedImageBytes.value,
                    onSharedImageConsumed = { sharedImageBytes.value = null },
                )
            }
        }

    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        @Suppress("DEPRECATION")
        val uri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: return
        if (intent.type?.startsWith("image/") != true) return
        runCatching {
            contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()?.let { bytes ->
            // Validate it's an image before accepting.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth > 0) {
                sharedImageBytes.value = bytes
            }
        }
    }
}
