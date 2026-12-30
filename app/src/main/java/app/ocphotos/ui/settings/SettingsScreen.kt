package app.ocphotos.ui.settings

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import app.ocphotos.BuildConfig
import app.ocphotos.R
import app.ocphotos.data.settings.AppSettings
import app.ocphotos.data.settings.ThemeMode
import app.ocphotos.ui.components.SignOutDialog
import app.ocphotos.ui.components.asText
import app.ocphotos.update.UpdateUiState
import app.ocphotos.util.TimeFormat

private const val SOURCE_URL = "https://github.com/gnacho/ocphotos-android"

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
    folders: FoldersUiState = FoldersUiState(loading = false),
    onAddRoot: (String) -> Unit = {},
    onRemoveRoot: (String) -> Unit = {},
    onAddIgnored: (String) -> Unit = {},
    onRemoveIgnored: (String) -> Unit = {},
    onSaveFolders: () -> Unit = {},
    onUseServerFolders: () -> Unit = {},
    onRetryFolders: () -> Unit = {},
    onOpenBrowse: (Boolean) -> Unit = {},
    onBrowseInto: (String) -> Unit = {},
    onBrowseUp: () -> Unit = {},
    onCloseBrowse: () -> Unit = {},
) {
    var confirmSignOut by remember { mutableStateOf(false) }

    // Without this the screen simply clips: the content is taller than a phone and the
    // rows below the fold, "Check for updates" among them, were unreachable (#38).
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(stringResource(R.string.settings_photo_folders), style = MaterialTheme.typography.titleMedium)
        PhotoFoldersSection(
            state = folders,
            onAddRoot = onAddRoot,
            onRemoveRoot = onRemoveRoot,
            onAddIgnored = onAddIgnored,
            onRemoveIgnored = onRemoveIgnored,
            onSave = onSaveFolders,
            onUseServer = onUseServerFolders,
            onRetry = onRetryFolders,
            onBrowse = onOpenBrowse,
        )

        HorizontalDivider(Modifier.padding(vertical = 16.dp))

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

        HorizontalDivider(Modifier.padding(vertical = 16.dp))

        AboutSection()
    }

    folders.browse?.let { browse ->
        FolderPickerDialog(
            state = browse,
            onInto = onBrowseInto,
            onUp = onBrowseUp,
            onUse = {
                val picked = browse.path.ifEmpty { "/" }
                if (browse.forIgnored) onAddIgnored(picked) else onAddRoot(picked)
                onCloseBrowse()
            },
            onDismiss = onCloseBrowse,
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

/**
 * Which folders the scan looks into and which subfolders it skips (#64). The backend
 * holds the lists per user (ocapps#187); saving asks for a scan, so the gallery
 * reflects the change without waiting for the next cycle.
 */
@Composable
private fun PhotoFoldersSection(
    state: FoldersUiState,
    onAddRoot: (String) -> Unit,
    onRemoveRoot: (String) -> Unit,
    onAddIgnored: (String) -> Unit,
    onRemoveIgnored: (String) -> Unit,
    onSave: () -> Unit,
    onUseServer: () -> Unit,
    onRetry: () -> Unit,
    onBrowse: (Boolean) -> Unit,
) {
    Text(
        stringResource(R.string.settings_photo_folders_help),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
    )

    when {
        state.loading -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LinearProgressIndicator(Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.settings_folders_loading),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        state.loadError != null -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    state.loadError.asText(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
            }
        }
        else -> {
            var rootInput by remember { mutableStateOf("") }
            var ignoredInput by remember { mutableStateOf("") }
            // A folder that was added (the list grew) clears the field; a rejected one
            // stays there so it can be fixed.
            LaunchedEffect(state.roots.size) { rootInput = "" }
            LaunchedEffect(state.ignored.size) { ignoredInput = "" }

            FolderList(
                folders = state.roots,
                removeLabel = stringResource(R.string.action_remove),
                onRemove = onRemoveRoot,
            )

            FolderInputRow(
                value = rootInput,
                onValueChange = { rootInput = it },
                placeholder = stringResource(R.string.settings_folder_input),
                addLabel = stringResource(R.string.settings_add_folder),
                browseLabel = stringResource(R.string.settings_browse),
                addEnabled = !state.saving && rootInput.isNotBlank(),
                onAdd = { onAddRoot(rootInput) },
                onBrowse = { onBrowse(false) },
            )

            Spacer(Modifier.padding(top = 4.dp))
            Text(
                scanningLabel(state),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.padding(top = 12.dp))
            Text(
                stringResource(R.string.settings_ignored_folders),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                stringResource(R.string.settings_ignored_folders_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )

            FolderList(
                folders = state.ignored,
                removeLabel = stringResource(R.string.action_remove),
                onRemove = onRemoveIgnored,
            )
            FolderInputRow(
                value = ignoredInput,
                onValueChange = { ignoredInput = it },
                placeholder = stringResource(R.string.settings_ignored_input),
                addLabel = stringResource(R.string.action_add),
                browseLabel = stringResource(R.string.settings_browse),
                addEnabled = !state.saving && ignoredInput.isNotBlank(),
                onAdd = { onAddIgnored(ignoredInput) },
                onBrowse = { onBrowse(true) },
            )

            state.addError?.let { error ->
                Text(
                    stringResource(folderErrorRes(error, ignored = true)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 12.dp),
            ) {
                Button(
                    onClick = onSave,
                    enabled = state.changed && !state.saving,
                ) {
                    Text(stringResource(R.string.action_save))
                }
                if (state.hasOwnSettings) {
                    TextButton(onClick = onUseServer, enabled = !state.saving) {
                        Text(stringResource(R.string.settings_use_server_folder))
                    }
                }
            }

            state.saveError?.let { error ->
                Text(
                    stringResource(folderErrorRes(error, ignored = false)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            state.serverError?.let { error ->
                Text(
                    error.asText(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            if (state.updating) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.settings_updating_library),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else if (state.saved && state.saveError == null && state.serverError == null) {
                Text(
                    stringResource(R.string.settings_folder_saved),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            state.lastScanAt?.let { at ->
                Text(
                    stringResource(R.string.settings_last_scan, TimeFormat.formatShortDate(at)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

private fun folderErrorRes(error: FolderError, ignored: Boolean): Int = when (error) {
    FolderError.FORMAT -> R.string.settings_folder_format
    FolderError.OUTSIDE_ROOTS -> R.string.settings_ignored_outside
    FolderError.NOT_FOUND -> R.string.settings_folder_not_found
    FolderError.CHECK_FAILED -> R.string.settings_folder_check_failed
}

@Composable
private fun scanningLabel(state: FoldersUiState): String {
    val saved = state.savedRoots
    return when {
        saved.size > 1 -> stringResource(R.string.settings_scanning_folders, saved.joinToString(", "))
        saved.size == 1 -> stringResource(R.string.settings_scanning_folder, saved[0])
        else -> {
            val effective = state.effectiveRoots.filter { it.isNotEmpty() }
            val shown = if (effective.isEmpty()) "/" else effective.joinToString(", ")
            stringResource(R.string.settings_scanning_server, shown)
        }
    }
}

@Composable
private fun FolderList(
    folders: List<String>,
    removeLabel: String,
    onRemove: (String) -> Unit,
) {
    folders.forEach { folder ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(
                Icons.Outlined.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                folder,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onRemove(folder) }) {
                Icon(Icons.Filled.Close, contentDescription = removeLabel)
            }
        }
    }
}

@Composable
private fun FolderInputRow(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    addLabel: String,
    browseLabel: String,
    addEnabled: Boolean,
    onAdd: () -> Unit,
    onBrowse: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder, style = MaterialTheme.typography.bodySmall) },
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onAdd, enabled = addEnabled) {
            Icon(Icons.Filled.Add, contentDescription = addLabel)
        }
        IconButton(onClick = onBrowse) {
            Icon(Icons.Outlined.FolderOpen, contentDescription = browseLabel)
        }
    }
}

/** Browses the real folders of the personal space through /api/settings/folders. */
@Composable
private fun FolderPickerDialog(
    state: BrowseState,
    onInto: (String) -> Unit,
    onUp: () -> Unit,
    onUse: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (state.forIgnored) R.string.settings_choose_folder_ignore
                    else R.string.settings_choose_folder
                )
            )
        },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "/" + state.path,
                    style = MaterialTheme.typography.titleSmall,
                )
                if (state.loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                }
                state.error?.let { error ->
                    Text(
                        error.asText(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
                if (state.path.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onUp)
                            .padding(vertical = 8.dp),
                    ) {
                        Icon(Icons.Outlined.Folder, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("../", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                state.folders.forEach { folder ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onInto(folder) }
                            .padding(vertical = 8.dp),
                    ) {
                        Icon(Icons.Outlined.Folder, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            folder.substringAfterLast('/'),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onUse, enabled = !state.loading && state.error == null) {
                Text(stringResource(R.string.settings_use_this_folder))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

@Composable
private fun AboutSection() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val version = stringResource(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)

    Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(R.string.about_description),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                clipboard.setText(AnnotatedString(version))
                Toast.makeText(context, R.string.about_copied, Toast.LENGTH_SHORT).show()
            }
            .padding(vertical = 10.dp),
    ) {
        Icon(
            Icons.Outlined.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(16.dp))
        Text(version, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                val opened = runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, SOURCE_URL.toUri())
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }.isSuccess
                if (!opened) {
                    Toast.makeText(context, R.string.about_link_failed, Toast.LENGTH_SHORT).show()
                }
            }
            .padding(vertical = 10.dp),
    ) {
        Icon(
            Icons.Outlined.Code,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(16.dp))
        Text(
            stringResource(R.string.about_source_code),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
    ) {
        Icon(
            Icons.Outlined.Description,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.about_license),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                stringResource(R.string.about_license_value),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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
