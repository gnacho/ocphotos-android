package app.photomap

import android.graphics.Bitmap
import android.util.LruCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * The pictures of a [PhotoClustersOverlay], by whatever tells the photos apart. What is not loaded yet is asked to
 * [load], which gets the side in pixels that is enough, and [onLoaded] says when to draw again.
 *
 * To be used from the main thread, where [scope] has to run too.
 */
class MapPictures<K : Any>(
    private val density: Float,
    private val scope: CoroutineScope,
    private val onLoaded: () -> Unit,
    private val load: suspend (K, Int) -> Bitmap?,
) {
    private val side = PhotoClustersOverlay.pictureSide(density)
    private val loaded = LruCache<K, Bitmap>(MAX_LOADED)
    private val turns = Semaphore(AT_ONCE)

    // Those that fail stay here, so that they are not asked for again on each frame.
    private val asked = HashSet<K>()

    operator fun get(photo: K): Bitmap? {
        loaded[photo]?.let { return it }
        if (asked.add(photo)) {
            scope.launch {
                val picture = try {
                    turns.withPermit {
                        // Twice the side, because one that is not square is cropped.
                        load(photo, side * 2)?.let {
                            withContext(Dispatchers.Default) {
                                mapPicture(it, side, PhotoClustersOverlay.pictureCorner(density))
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                } ?: return@launch
                loaded.put(photo, picture)
                asked.remove(photo)
                onLoaded()
            }
        }
        return null
    }

    private companion object {
        const val MAX_LOADED = 200
        const val AT_ONCE = 4
    }
}
