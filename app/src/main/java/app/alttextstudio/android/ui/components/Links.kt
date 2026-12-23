/*
 * File purpose: Opens reference links without crashing when the phone has no browser.
 * Primary components: openLink, ReferenceLink.
 * Inputs/outputs: Takes a context and an https URL; starts the system viewer or shows a short notice.
 */
package app.alttextstudio.android.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri

fun openLink(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "No browser is available to open this link.", Toast.LENGTH_LONG).show()
    }
}

/**
 * A cited source that opens in the browser. The label stays small, but the
 * touch target is 48 dp tall so it can be hit, and it is announced as a link
 * that opens the browser.
 */
@Composable
fun ReferenceLink(text: String, url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(onClickLabel = "open in browser", role = Role.Button) { openLink(context, url) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}
