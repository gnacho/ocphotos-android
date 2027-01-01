package app.ocphotos.data.repo

import app.ocphotos.data.remote.dto.PlaceDto
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

// Last list of places seen by the map, so the next visit paints markers at once
// instead of waiting for GET /places (#103). One entry only, tagged with the
// account it belongs to: another account on the same device never sees it.
interface PlacesCache {
    suspend fun read(account: String): List<PlaceDto>?
    suspend fun write(account: String, places: List<PlaceDto>)
    suspend fun clear()
}

object NoPlacesCache : PlacesCache {
    override suspend fun read(account: String): List<PlaceDto>? = null
    override suspend fun write(account: String, places: List<PlaceDto>) {}
    override suspend fun clear() {}
}

class FilePlacesCache(
    private val file: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : PlacesCache {

    @Serializable
    private data class Entry(val account: String, val places: List<PlaceDto>)

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun read(account: String): List<PlaceDto>? = withContext(io) {
        try {
            if (!file.exists()) return@withContext null
            val entry = json.decodeFromString(Entry.serializer(), file.readText())
            entry.places.takeIf { entry.account == account }
        } catch (_: IOException) {
            null
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    override suspend fun write(account: String, places: List<PlaceDto>) = withContext(io) {
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            tmp.writeText(json.encodeToString(Entry.serializer(), Entry(account, places)))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
            Unit
        } catch (_: IOException) {
            // A cache that cannot be written only costs the next visit its head start.
        }
    }

    override suspend fun clear() = withContext(io) {
        file.delete()
        Unit
    }
}
