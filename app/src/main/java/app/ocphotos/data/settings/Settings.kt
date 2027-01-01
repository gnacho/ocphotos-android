package app.ocphotos.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Runtime status of the last camera backup, shown on the settings screen. */
data class CameraBackupStatus(
    /** When the last run finished, epoch millis. */
    val lastRunAt: Long? = null,
    val pendingCount: Int = 0,
    /** String resource of the last error; 0 means none. */
    val errorRes: Int = 0,
    val errorArg: String? = null,
)

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val syncIntervalMinutes: Int = 15,
    val cameraBackupEnabled: Boolean = false,
    val cameraBackupWifiOnly: Boolean = true,
    val cameraBackupChargingOnly: Boolean = false,
    val cameraBackupIncludeExisting: Boolean = false,
    /** Chosen destination folder for the backup; "" means automatic (<first root>/Camera). */
    val cameraBackupFolder: String = "",
    /** When camera backup was last enabled, epoch millis. */
    val cameraBackupEnabledAt: Long = 0L,
    val cameraBackupStatus: CameraBackupStatus = CameraBackupStatus(),
)

interface SettingsStore {
    val settings: Flow<AppSettings>
    suspend fun setTheme(mode: ThemeMode)
    suspend fun setSyncInterval(minutes: Int)
    suspend fun setCameraBackupEnabled(enabled: Boolean)
    suspend fun setCameraBackupWifiOnly(wifiOnly: Boolean)
    suspend fun setCameraBackupChargingOnly(chargingOnly: Boolean)
    suspend fun setCameraBackupIncludeExisting(includeExisting: Boolean)
    suspend fun setCameraBackupFolder(folder: String)
    suspend fun setCameraBackupStatus(status: CameraBackupStatus)
}

private val Context.settingsDataStore: DataStore<Preferences> by
    preferencesDataStore(name = "settings")

class DataStoreSettingsStore(private val context: Context) : SettingsStore {
    private val keyTheme = stringPreferencesKey("theme")
    private val keyInterval = stringPreferencesKey("sync_interval")
    private val keyCameraBackupEnabled = booleanPreferencesKey("camera_backup_enabled")
    private val keyCameraBackupWifiOnly = booleanPreferencesKey("camera_backup_wifi_only")
    private val keyCameraBackupChargingOnly = booleanPreferencesKey("camera_backup_charging_only")
    private val keyCameraBackupIncludeExisting = booleanPreferencesKey("camera_backup_include_existing")
    private val keyCameraBackupFolder = stringPreferencesKey("camera_backup_folder")
    private val keyCameraBackupEnabledAt = longPreferencesKey("camera_backup_enabled_at")
    private val keyCameraBackupLastRunAt = longPreferencesKey("camera_backup_last_run_at")
    private val keyCameraBackupPending = intPreferencesKey("camera_backup_pending")
    private val keyCameraBackupErrorRes = intPreferencesKey("camera_backup_error_res")
    private val keyCameraBackupErrorArg = stringPreferencesKey("camera_backup_error_arg")

    override val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            theme = prefs[keyTheme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            syncIntervalMinutes = prefs[keyInterval]?.toIntOrNull() ?: 15,
            cameraBackupEnabled = prefs[keyCameraBackupEnabled] ?: false,
            cameraBackupWifiOnly = prefs[keyCameraBackupWifiOnly] ?: true,
            cameraBackupChargingOnly = prefs[keyCameraBackupChargingOnly] ?: false,
            cameraBackupIncludeExisting = prefs[keyCameraBackupIncludeExisting] ?: false,
            cameraBackupFolder = prefs[keyCameraBackupFolder] ?: "",
            cameraBackupEnabledAt = prefs[keyCameraBackupEnabledAt] ?: 0L,
            cameraBackupStatus = CameraBackupStatus(
                lastRunAt = prefs[keyCameraBackupLastRunAt],
                pendingCount = prefs[keyCameraBackupPending] ?: 0,
                errorRes = prefs[keyCameraBackupErrorRes] ?: 0,
                errorArg = prefs[keyCameraBackupErrorArg],
            ),
        )
    }

    override suspend fun setTheme(mode: ThemeMode) {
        context.settingsDataStore.edit { it[keyTheme] = mode.name }
    }

    override suspend fun setSyncInterval(minutes: Int) {
        context.settingsDataStore.edit { it[keyInterval] = minutes.toString() }
    }

    override suspend fun setCameraBackupEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[keyCameraBackupEnabled] = enabled
            if (enabled) {
                // A fresh enable starts a new "from now on" window and clears any stale error.
                prefs[keyCameraBackupEnabledAt] = System.currentTimeMillis()
                prefs[keyCameraBackupIncludeExisting] = false
                prefs.remove(keyCameraBackupErrorRes)
                prefs.remove(keyCameraBackupErrorArg)
            } else {
                prefs.remove(keyCameraBackupEnabledAt)
                prefs.remove(keyCameraBackupIncludeExisting)
            }
        }
    }

    override suspend fun setCameraBackupWifiOnly(wifiOnly: Boolean) {
        context.settingsDataStore.edit { it[keyCameraBackupWifiOnly] = wifiOnly }
    }

    override suspend fun setCameraBackupChargingOnly(chargingOnly: Boolean) {
        context.settingsDataStore.edit { it[keyCameraBackupChargingOnly] = chargingOnly }
    }

    override suspend fun setCameraBackupIncludeExisting(includeExisting: Boolean) {
        context.settingsDataStore.edit { it[keyCameraBackupIncludeExisting] = includeExisting }
    }

    override suspend fun setCameraBackupFolder(folder: String) {
        context.settingsDataStore.edit { it[keyCameraBackupFolder] = folder }
    }

    override suspend fun setCameraBackupStatus(status: CameraBackupStatus) {
        context.settingsDataStore.edit { prefs ->
            status.lastRunAt?.let { prefs[keyCameraBackupLastRunAt] = it }
                ?: prefs.remove(keyCameraBackupLastRunAt)
            prefs[keyCameraBackupPending] = status.pendingCount
            if (status.errorRes != 0) {
                prefs[keyCameraBackupErrorRes] = status.errorRes
                status.errorArg?.let { prefs[keyCameraBackupErrorArg] = it }
                    ?: prefs.remove(keyCameraBackupErrorArg)
            } else {
                prefs.remove(keyCameraBackupErrorRes)
                prefs.remove(keyCameraBackupErrorArg)
            }
        }
    }
}
