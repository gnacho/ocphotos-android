package app.ocphotos.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.ocphotos.data.settings.AppSettings
import app.ocphotos.data.settings.ThemeMode
import app.ocphotos.ui.components.SignOutDialog
import app.ocphotos.update.UpdateUiState
import androidx.compose.ui.res.stringResource
import app.ocphotos.R

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onTheme: (ThemeMode) -> Unit,
    onInterval: (Int) -> Unit,
    onLogout: () -> Unit,
    onRebuildLibrary: () -> Unit,
    updateState: UpdateUiState,
    onCheckUpdates: () -> Unit,
    onShowUpdate: () -> Unit,
) {
    var confirmSignOut by remember { mutableStateOf(false) }

    Column(Modifier.padding(16.dp)) {
        Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleMedium)
        ThemeMode.entries.forEach { mode ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onTheme(mode) }
                    .padding(vertical = 4.dp),
            ) {
                RadioButton(selected = settings.theme == mode, onClick = { onTheme(mode) })
                Text(themeLabel(mode))
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))

        Text(stringResource(R.string.settings_sync_interval), style = MaterialTheme.typography.titleMedium)
        listOf(5, 15, 30, 60).forEach { minutes ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onInterval(minutes) }
                    .padding(vertical = 4.dp),
            ) {
                RadioButton(
                    selected = settings.syncIntervalMinutes == minutes,
                    onClick = { onInterval(minutes) },
                )
                Text(stringResource(R.string.settings_minutes, minutes))
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onRebuildLibrary() }
                .padding(vertical = 12.dp),
        ) {
            Icon(
                Icons.Filled.Refresh,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.settings_rebuild_library),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    stringResource(R.string.settings_rebuild_library_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))

        Text(stringResource(R.string.settings_account), style = MaterialTheme.typography.titleMedium)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { confirmSignOut = true }
                .padding(vertical = 12.dp),
        ) {
            Icon(
                Icons.Filled.Logout,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.width(16.dp))
            Text(stringResource(R.string.nav_sign_out), color = MaterialTheme.colorScheme.error)
        }

        HorizontalDivider(Modifier.padding(vertical = 16.dp))

        UpdateRow(
            state = updateState,
            onCheck = onCheckUpdates,
            onShowUpdate = onShowUpdate,
        )
    }

    if (confirmSignOut) {
        SignOutDialog(
            onConfirm = {
                confirmSignOut = false
                onLogout()
            },
            onDismiss = { confirmSignOut = false },
        )
    }
}

@Composable
private fun themeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.SYSTEM -> R.string.settings_theme_system
        ThemeMode.LIGHT -> R.string.settings_theme_light
        ThemeMode.DARK -> R.string.settings_theme_dark
    },
)

/**
 * "Check for updates": asks GitHub when nothing is known, and reopens the announcement when a
 * newer release was already found.
 */
@Composable
private fun UpdateRow(state: UpdateUiState, onCheck: () -> Unit, onShowUpdate: () -> Unit) {
    val release = state.update?.latest
    val subtitle = when {
        state.checking -> stringResource(R.string.update_checking)
        state.ready != null -> stringResource(R.string.update_ready, state.ready)
        release != null -> stringResource(R.string.update_available_row, release.version)
        else -> null
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !state.checking) {
                if (release != null) onShowUpdate() else onCheck()
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Icon(
            Icons.Outlined.FileDownload,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.update_check), style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
