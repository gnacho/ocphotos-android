package app.ocphotos.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Switch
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
import androidx.core.content.ContextCompat
import app.ocphotos.backup.CameraBackupPaths
import app.ocphotos.backup.MediaFolder
import app.ocphotos.BuildConfig
import app.ocphotos.R
import app.ocphotos.data.settings.AppSettings
import app.ocphotos.data.settings.CameraBackupRule
import app.ocphotos.data.settings.CameraBackupStatus
import app.ocphotos.data.settings.ThemeMode
import app.ocphotos.sync.SyncScheduler
import app.ocphotos.ui.components.SignOutDialog
import app.ocphotos.ui.components.asText
import app.ocphotos.update.UpdateChannel
import app.ocphotos.update.UpdateUiState
import app.ocphotos.util.TimeFormat
import app.ocphotos.util.UiError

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
    onUpdateChannel: (UpdateChannel) -> Unit = {},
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
    onCameraBackupEnabled: (Boolean) -> Unit = {},
    onCameraBackupWifiOnly: (Boolean) -> Unit = {},
    onCameraBackupChargingOnly: (Boolean) -> Unit = {},
    onCameraBackupIncludeExisting: (Boolean) -> Unit = {},
    backupFolders: BackupFoldersState = BackupFoldersState(),
    onAddBackupRule: (String, String) -> Unit = { _, _ -> },
    onRemoveBackupRule: (String) -> Unit = {},
    onChangeBackupRuleDestination: (String, String) -> Unit = { _, _ -> },
    onLoadBackupFolders: () -> Unit = {},
    onOpenBackupDestination: (String, String) -> Unit = { _, _ -> },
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

        Text(stringResource(R.string.settings_camera_backup), style = MaterialTheme.typography.titleMedium)
        CameraBackupSection(
            settings = settings,
            folders = folders,
            backupFolders = backupFolders,
            onEnabled = onCameraBackupEnabled,
            onWifiOnly = onCameraBackupWifiOnly,
            onChargingOnly = onCameraBackupChargingOnly,
            onIncludeExisting = onCameraBackupIncludeExisting,
            onAddBackupRule = onAddBackupRule,
            onRemoveBackupRule = onRemoveBackupRule,
            onLoadBackupFolders = onLoadBackupFolders,
            onOpenBackupDestination = onOpenBackupDestination,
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
        SyncScheduler.INTERVAL_OPTIONS.forEach { minutes ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onInterval(minutes) }
                    .padding(vertical = 4.dp),
            ) {
                RadioButton(
                    selected = SyncScheduler.normalize(settings.syncIntervalMinutes) == minutes.toLong(),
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
        UpdateChannelChoice(selected = updateState.channel, onChannel = onUpdateChannel)

        HorizontalDivider(Modifier.padding(vertical = 16.dp))

        AboutSection()
    }

    folders.browse?.takeIf { it.backupSource != null }?.let { browse ->
        val source = browse.backupSource.orEmpty()
        val save = { destination: String ->
            if (settings.cameraBackupRules.any { it.sourcePath == source }) {
                onChangeBackupRuleDestination(source, destination)
            } else {
                onAddBackupRule(source, destination)
            }
            onCloseBrowse()
        }
        BackupDestinationDialog(
            state = browse,
            automatic = folders.automaticBackupDestination,
            indexed = folders.isIndexedBackupDestination(browse.path),
            onInto = onBrowseInto,
            onUp = onBrowseUp,
            onUse = { folder -> save(folder.ifEmpty { "/" }) },
            onUseAutomatic = { save("") },
            onDismiss = onCloseBrowse,
        )
    }

    folders.browse?.takeIf { it.backupSource == null }?.let { browse ->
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
 * Opt-in "Camera backup" (#85): uploads phone photos/videos to OpenCloud, folder by
 * folder. The toggle requests media read permission the first time; a denial leaves
 * the feature off and explains why, and partial access (a user-selected subset) still
 * enables it. Each rule maps one phone folder to a destination on the server.
 */
@Composable
private fun CameraBackupSection(
    settings: AppSettings,
    folders: FoldersUiState,
    backupFolders: BackupFoldersState,
    onEnabled: (Boolean) -> Unit,
    onWifiOnly: (Boolean) -> Unit,
    onChargingOnly: (Boolean) -> Unit,
    onIncludeExisting: (Boolean) -> Unit,
    onAddBackupRule: (String, String) -> Unit,
    onRemoveBackupRule: (String) -> Unit,
    onLoadBackupFolders: () -> Unit,
    onOpenBackupDestination: (String, String) -> Unit,
) {
    val context = LocalContext.current
    var permissionDenied by remember { mutableStateOf(false) }
    var folderPickerOpen by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        if (result.values.any { it } || hasPartialMediaAccess(context)) {
            onEnabled(true)
        } else {
            permissionDenied = true
        }
    }

    // The label of each phone folder comes from MediaStore; load them once the feature
    // is on so the rule rows can show "label -> destination" and the picker is ready.
    LaunchedEffect(settings.cameraBackupEnabled) {
        if (settings.cameraBackupEnabled && hasMediaPermission(context)) onLoadBackupFolders()
    }

    Text(
        stringResource(R.string.settings_camera_backup_desc),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
    )

    SwitchRow(
        title = stringResource(R.string.settings_camera_backup),
        checked = settings.cameraBackupEnabled,
        onCheckedChange = { checked ->
            if (checked) {
                if (hasMediaPermission(context)) onEnabled(true)
                else permissionLauncher.launch(mediaPermissions())
            } else {
                permissionDenied = false
                onEnabled(false)
            }
        },
    )

    if (settings.cameraBackupEnabled) {
        SwitchRow(
            title = stringResource(R.string.settings_camera_backup_wifi_only),
            checked = settings.cameraBackupWifiOnly,
            onCheckedChange = onWifiOnly,
        )
        SwitchRow(
            title = stringResource(R.string.settings_camera_backup_charging_only),
            checked = settings.cameraBackupChargingOnly,
            onCheckedChange = onChargingOnly,
        )
        SwitchRow(
            title = stringResource(R.string.settings_camera_backup_include_existing),
            checked = settings.cameraBackupIncludeExisting,
            onCheckedChange = onIncludeExisting,
        )
    }

    val ready = !folders.loading && folders.loadError == null
    val enabled = settings.cameraBackupEnabled && ready

    if (settings.cameraBackupEnabled && !hasMediaPermission(context)) {
        Text(
            stringResource(R.string.settings_camera_backup_permission_denied),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 4.dp),
        )
    } else {
        BackupFoldersSection(
            rules = settings.cameraBackupRules,
            folders = folders,
            available = backupFolders.available,
            enabled = enabled,
            onAdd = { folderPickerOpen = true },
            onChangeDestination = { rule -> onOpenBackupDestination(rule.sourcePath, rule.destination) },
            onRemove = onRemoveBackupRule,
        )
    }

    if (permissionDenied) {
        Text(
            stringResource(R.string.settings_camera_backup_permission_denied),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 4.dp),
        )
    }

    BackupStatusLine(settings.cameraBackupStatus)

    if (folderPickerOpen) {
        PhoneFolderPickerDialog(
            folders = backupFolders.available.filter { folder ->
                settings.cameraBackupRules.none {
                    CameraBackupPaths.normaliseSource(it.sourcePath) ==
                        CameraBackupPaths.normaliseSource(folder.relativePath)
                }
            },
            loading = backupFolders.loading,
            onSelect = { folder ->
                folderPickerOpen = false
                onOpenBackupDestination(folder.relativePath, "")
            },
            onDismiss = { folderPickerOpen = false },
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun BackupStatusLine(status: CameraBackupStatus) {
    val lastBackup = status.lastRunAt
        ?.let { stringResource(R.string.settings_camera_backup_last_backup, TimeFormat.formatDateTime(it / 1000)) }
        ?: stringResource(R.string.settings_camera_backup_never)
    Column(Modifier.padding(top = 4.dp)) {
        Text(
            lastBackup,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (status.pendingCount > 0) {
            Text(
                stringResource(R.string.settings_camera_backup_pending, status.pendingCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (status.errorRes != 0) {
            Text(
                UiError(status.errorRes, status.errorArg).asText(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

/**
 * The per-folder "Folders" list of the camera backup: one row per rule showing the
 * phone folder and where its items go, plus an "Add folder" action. Disabled while the
 * backup is off or the folders that feed the destination choices have not loaded.
 */
@Composable
private fun BackupFoldersSection(
    rules: List<CameraBackupRule>,
    folders: FoldersUiState,
    available: List<MediaFolder>,
    enabled: Boolean,
    onAdd: () -> Unit,
    onChangeDestination: (CameraBackupRule) -> Unit,
    onRemove: (String) -> Unit,
) {
    Text(
        stringResource(R.string.settings_camera_backup_folders),
        style = MaterialTheme.typography.titleSmall,
    )
    Text(
        stringResource(R.string.settings_camera_backup_folders_help),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
    )

    val ready = !folders.loading && folders.loadError == null
    rules.forEach { rule ->
        BackupRuleRow(
            rule = rule,
            roots = folders.effectiveRoots,
            ready = ready,
            label = backupFolderLabel(
                rule,
                available,
                stringResource(R.string.settings_camera_backup_storage_root),
            ),
            enabled = enabled,
            onChangeDestination = { onChangeDestination(rule) },
            onRemove = { onRemove(rule.sourcePath) },
        )
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onAdd)
            .padding(vertical = 8.dp),
    ) {
        Icon(
            Icons.Filled.Add,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(16.dp))
        Text(
            stringResource(R.string.settings_add_folder),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun BackupRuleRow(
    rule: CameraBackupRule,
    roots: List<String>,
    ready: Boolean,
    label: String,
    enabled: Boolean,
    onChangeDestination: () -> Unit,
    onRemove: () -> Unit,
) {
    val destination = when {
        ready -> CameraBackupPaths.destinationFolder(roots, rule.destination).ifEmpty { "/" }
        rule.destination.isNotBlank() -> CameraBackupPaths.normalise(rule.destination).ifEmpty { "/" }
        else -> stringResource(R.string.settings_camera_backup_destination_automatic)
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onChangeDestination)
            .padding(vertical = 8.dp),
    ) {
        Icon(
            Icons.Outlined.Folder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(R.string.settings_camera_backup_rule_to, rule.sourcePath, destination),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRemove, enabled = enabled) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_remove))
        }
    }
}

/** Label of a rule's phone folder: the MediaStore bucket name when known, else the path. */
private fun backupFolderLabel(
    rule: CameraBackupRule,
    available: List<MediaFolder>,
    rootLabel: String,
): String = CameraBackupPaths.phoneFolderLabel(
    rule.sourcePath,
    available.firstOrNull { it.relativePath == rule.sourcePath }?.label,
    rootLabel,
)

/** Picks a phone folder (MediaStore bucket) to add to the backup, showing its count. */
@Composable
private fun PhoneFolderPickerDialog(
    folders: List<MediaFolder>,
    loading: Boolean,
    onSelect: (MediaFolder) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.settings_add_folder))
        },
        text = {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                if (loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                } else if (folders.isEmpty()) {
                    Text(
                        stringResource(R.string.settings_camera_backup_no_folders),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                folders.forEach { folder ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(folder) }
                            .padding(vertical = 8.dp),
                    ) {
                        Icon(Icons.Outlined.Folder, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                CameraBackupPaths.phoneFolderLabel(
                                    folder.relativePath,
                                    folder.label,
                                    stringResource(R.string.settings_camera_backup_storage_root),
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                folder.relativePath,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            stringResource(R.string.settings_camera_backup_item_count, folder.count),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        },
    )
}

/**
 * Browses the folders of the personal space (GET /api/settings/folders) to choose
 * where a phone folder is backed up (#85): any folder, a new one under the current
 * folder (created on the first upload), or the automatic default. Warns when the
 * folder is outside the scanned folders, since those uploads do not show in the app.
 */
@Composable
private fun BackupDestinationDialog(
    state: BrowseState,
    automatic: String,
    indexed: Boolean,
    onInto: (String) -> Unit,
    onUp: () -> Unit,
    onUse: (String) -> Unit,
    onUseAutomatic: () -> Unit,
    onDismiss: () -> Unit,
) {
    var newFolder by remember(state.path) { mutableStateOf("") }
    val newPath = CameraBackupPaths.childFolder(state.path, newFolder)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.settings_camera_backup_choose_destination))
        },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                TextButton(onClick = onUseAutomatic) {
                    Text(stringResource(R.string.settings_camera_backup_use_automatic, automatic))
                }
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
                if (!state.loading && state.error == null && !indexed) {
                    Text(
                        stringResource(R.string.settings_camera_backup_not_indexed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                if (!state.loading && state.error == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newFolder,
                            onValueChange = { newFolder = it },
                            placeholder = {
                                Text(
                                    stringResource(R.string.settings_camera_backup_new_folder),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { newPath?.let(onUse) },
                            enabled = newPath != null,
                        ) {
                            Icon(
                                Icons.Filled.Add,
                                contentDescription = stringResource(R.string.settings_camera_backup_create_and_use),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onUse(state.path) },
                enabled = !state.loading && state.error == null,
            ) {
                Text(stringResource(R.string.settings_use_this_folder))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/** Permissions to read MediaStore: READ_MEDIA_* on Android 13+, READ_EXTERNAL_STORAGE below. */
private fun mediaPermissions(): Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

private fun hasMediaPermission(context: Context): Boolean =
    mediaPermissions().any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    } || hasPartialMediaAccess(context)

/** Android 14+ "Select photos": the user granted a subset, not the whole library. */
private fun hasPartialMediaAccess(context: Context): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        ) == PackageManager.PERMISSION_GRANTED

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
 * "Update channel" (#116): stable releases from GitHub, or every build in the F-Droid repository,
 * dev builds included. Nothing is selected until the stored channel has been read.
 */
@Composable
private fun UpdateChannelChoice(selected: UpdateChannel?, onChannel: (UpdateChannel) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(stringResource(R.string.update_channel), style = MaterialTheme.typography.titleSmall)
        UpdateChannel.entries.forEach { channel ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onChannel(channel) }
                    .padding(vertical = 4.dp),
            ) {
                RadioButton(selected = selected == channel, onClick = { onChannel(channel) })
                Text(
                    stringResource(
                        when (channel) {
                            UpdateChannel.STABLE -> R.string.update_channel_stable
                            UpdateChannel.DEV -> R.string.update_channel_dev
                        },
                    ),
                )
            }
        }
        Text(
            stringResource(R.string.update_channel_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * "Check for updates": asks the update channel when nothing is known, and reopens the announcement when a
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
