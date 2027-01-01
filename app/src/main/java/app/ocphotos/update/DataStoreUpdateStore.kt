package app.ocphotos.update

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.updateDataStore: DataStore<Preferences> by preferencesDataStore(name = "updates")

/**
 * [UpdateState] kept in its own DataStore file, away from the app's settings. Each channel keeps
 * its own state under its [prefix] (none for the stable channel, as before #116).
 */
class DataStoreUpdateStore(
    private val context: Context,
    prefix: String = "",
) : UpdateStore {

    private val checkedAtKey = longPreferencesKey("${prefix}checked_at")
    private val retryAtKey = longPreferencesKey("${prefix}retry_at")
    private val skippedKey = stringPreferencesKey("${prefix}skipped_version")
    private val releasesKey = stringPreferencesKey("${prefix}releases")

    override suspend fun read(): UpdateState {
        val prefs = context.updateDataStore.data.first()
        return UpdateState(
            checkedAt = prefs[checkedAtKey] ?: 0,
            retryAt = prefs[retryAtKey] ?: 0,
            skipped = prefs[skippedKey],
            releases = prefs[releasesKey],
        )
    }

    override suspend fun write(state: UpdateState) {
        context.updateDataStore.edit { prefs ->
            prefs[checkedAtKey] = state.checkedAt
            prefs[retryAtKey] = state.retryAt
            state.skipped?.let { prefs[skippedKey] = it } ?: prefs.remove(skippedKey)
            state.releases?.let { prefs[releasesKey] = it } ?: prefs.remove(releasesKey)
        }
    }
}

/**
 * The update channel the user chose, in the updates DataStore; [default] (the build's
 * `UPDATE_CHANNEL_DEFAULT`) until the user picks one.
 */
class DataStoreUpdateChannelStore(
    private val context: Context,
    private val default: UpdateChannel,
) : UpdateChannelStore {

    override suspend fun channel(): UpdateChannel =
        UpdateChannel.of(context.updateDataStore.data.first()[Channel]) ?: default

    override suspend fun setChannel(channel: UpdateChannel) {
        context.updateDataStore.edit { it[Channel] = channel.key }
    }

    private companion object {
        val Channel = stringPreferencesKey("channel")
    }
}
