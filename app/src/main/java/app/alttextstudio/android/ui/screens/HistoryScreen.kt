/*
 * File purpose: Displays and manages locally stored Android alt-text history.
 * Primary components: HistoryScreen, HistoryRow, copy/delete actions, generation provenance labels.
 * Inputs/outputs: Reads Room history rows and exposes clipboard copy or row deletion through user actions.
 */
package app.alttextstudio.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.alttextstudio.android.AltTextApp
import app.alttextstudio.android.R
import app.alttextstudio.android.core.models.ComposerKind
import app.alttextstudio.android.core.models.LengthPreset
import app.alttextstudio.android.data.HistoryEntity
import app.alttextstudio.android.ui.components.ReportDescriptionDialog
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun HistoryScreen(
    app: AltTextApp,
    modifier: Modifier = Modifier,
) {
    val items by app.database.historyDao().observeAll().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val dateFmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var reportId by rememberSaveable { mutableStateOf<String?>(null) }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear all history?") },
            text = { Text("This permanently deletes the descriptions and thumbnails saved on this phone.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    scope.launch { app.database.historyDao().clear() }
                }) { Text("Clear all") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Keep history") } },
        )
    }

    items.firstOrNull { it.id == reportId }?.let { item ->
        ReportDescriptionDialog(
            description = item.describeText,
            engineLabel = provenanceLabel(item.composerKind),
            onDismiss = { reportId = null },
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.tab_history),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    if (items.size == 1) "1 saved description" else "${items.size} saved descriptions",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (items.isNotEmpty()) {
                TextButton(onClick = { confirmClear = true }) {
                    Text("Clear all")
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        if (items.isEmpty()) {
            Text(
                stringResource(R.string.no_history),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 32.dp),
            )
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 32.dp),
            ) {
                items(items, key = { it.id }) { item ->
                    HistoryRow(
                        item = item,
                        dateLabel = dateFmt.format(Date(item.createdAt)),
                        onCopy = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("alt text", item.describeText))
                        },
                        onDelete = {
                            scope.launch { app.database.historyDao().delete(item.id) }
                        },
                        onReport = { reportId = item.id },
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(
    item: HistoryEntity,
    dateLabel: String,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
    onReport: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val thumb = item.thumbnailJpeg?.let {
                BitmapFactory.decodeByteArray(it, 0, it.size)
            }
            if (thumb != null) {
                Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = null,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Surface(
                    modifier = Modifier.size(72.dp),
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.background,
                ) {}
            }

            Column(Modifier.weight(1f)) {
                Text(
                    item.describeText.ifBlank { "(empty alt — decorative)" },
                    // The action column is three buttons tall; use that height for text.
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(4.dp))
                val provenance = provenanceLabel(item.composerKind)
                Text(
                    "$dateLabel · $provenance · ${lengthLabel(item.lengthPreset)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Column {
                IconButton(onClick = onCopy) {
                    Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy alt text")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.Delete, contentDescription = "Delete")
                }
                if (item.composerKind != ComposerKind.MANUAL.name && item.describeText.isNotBlank()) {
                    IconButton(onClick = onReport) {
                        Icon(Icons.Outlined.Flag, contentDescription = "Report this description")
                    }
                }
            }
        }
    }
}

private fun provenanceLabel(composerKind: String): String =
    ComposerKind.entries.firstOrNull { it.name == composerKind }?.label
        ?: composerKind.lowercase().replace('_', ' ')

/** History stores the preset's enum name; show the label people picked, not DETAILED_WAI. */
internal fun lengthLabel(lengthPreset: String): String =
    LengthPreset.entries.firstOrNull { it.name == lengthPreset }?.label
        ?: lengthPreset.lowercase().replace('_', ' ')
