package app.alttextstudio.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.alttextstudio.android.AltTextApp
import app.alttextstudio.android.R
import app.alttextstudio.android.ui.screens.AltTextScreen
import app.alttextstudio.android.ui.screens.HistoryScreen
import app.alttextstudio.android.ui.screens.SettingsScreen

@Composable
fun AltTextRoot(
    app: AltTextApp,
    pendingSharedImage: ByteArray?,
    onSharedImageConsumed: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    // The default selected label uses the orange secondary color, which is
    // about 2:1 against the bar. Keep the pill; write the label in ink.
    val tabColors = NavigationBarItemDefaults.colors(
        selectedTextColor = MaterialTheme.colorScheme.onSurface,
    )

    // Back from History or Settings returns to the main tab; from there it leaves the app.
    BackHandler(enabled = tab != 0) { tab = 0 }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    icon = { Icon(Icons.Outlined.Image, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_alt_text)) },
                    colors = tabColors,
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    icon = { Icon(Icons.Outlined.History, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_history)) },
                    colors = tabColors,
                )
                NavigationBarItem(
                    selected = tab == 2,
                    onClick = { tab = 2 },
                    icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                    label = { Text(stringResource(R.string.tab_settings)) },
                    colors = tabColors,
                )
            }
        },
    ) { padding ->
        when (tab) {
            0 -> AltTextScreen(
                app = app,
                pendingSharedImage = pendingSharedImage,
                onSharedImageConsumed = onSharedImageConsumed,
                modifier = Modifier.padding(padding),
            )
            1 -> HistoryScreen(
                app = app,
                modifier = Modifier.padding(padding),
            )
            else -> SettingsScreen(
                app = app,
                modifier = Modifier.padding(padding),
            )
        }
    }
}
