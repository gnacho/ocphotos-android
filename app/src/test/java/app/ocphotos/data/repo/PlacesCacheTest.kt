package app.ocphotos.data.repo

import app.ocphotos.data.remote.dto.PlaceDto
import app.ocphotos.data.session.Session
import app.ocphotos.testutil.FakePhotosApi
import app.ocphotos.testutil.assetDto
import app.ocphotos.testutil.buildRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import retrofit2.HttpException

// #103: the map paints the last places it saw, per account, and opens a place
// without downloading the whole /geo list.
class PlacesCacheTest {

    @get:Rule val tmp = TemporaryFolder()

    private val places = listOf(
        PlaceDto(40.42, -3.70, count = 2, coverId = 1, name = "Madrid"),
        PlaceDto(41.39, 2.17, count = 1, coverId = 3),
    )

    private fun cache() = FilePlacesCache(tmp.root.resolve("places.json"), Dispatchers.Unconfined)

    @Test
    fun `file cache round trips and is scoped to the account`() = runTest {
        val cache = cache()
        assertNull(cache.read("a"))
        cache.write("a", places)
        assertEquals(places, cache.read("a"))
        assertNull("another account must not see it", cache.read("b"))
        cache.clear()
        assertNull(cache.read("a"))
    }

    @Test
    fun `a corrupt cache file reads as empty`() = runTest {
        tmp.root.resolve("places.json").writeText("{not json")
        assertNull(cache().read("a"))
    }

    @Test
    fun `repository caches the last places and drops them on logout`() = runTest {
        val api = FakePhotosApi().apply { placesResult = places }
        val cache = cache()
        val repo = buildRepository(api = api, placesCache = cache)
        assertNull(repo.cachedPlaces())

        assertEquals(places, repo.places())
        assertEquals(places, repo.cachedPlaces())

        // Same server, another user: nothing to show.
        repo.bind(Session("https://test.example.com", "other", "token"))
        assertNull(repo.cachedPlaces())

        repo.bind(Session("https://test.example.com", "user", "token"))
        assertEquals(places, repo.cachedPlaces())
        repo.logout()
        assertNull(cache.read("https://test.example.com|user"))
    }

    @Test
    fun `a failed places call keeps the previous cache`() = runTest {
        val api = FakePhotosApi().apply { placesResult = places }
        val repo = buildRepository(api = api, placesCache = cache())
        repo.places()
        api.placesError = java.io.IOException("offline")
        try {
            repo.places()
            fail("expected the error")
        } catch (_: java.io.IOException) {
        }
        assertEquals(places, repo.cachedPlaces())
    }

    @Test
    fun `place photos come from the server lookup, not from geo`() = runTest {
        val api = FakePhotosApi().apply { placeAssetsResult = listOf(assetDto(1, 10), assetDto(2, 20)) }
        val repo = buildRepository(api = api)
        val got = repo.placeAssets(places[0])
        assertEquals(listOf(1L, 2L), got.map { it.id })
        assertEquals(listOf(40.42 to -3.70), api.placeAssetsCalls)
        assertEquals(0, api.geoCalls)
    }

    @Test
    fun `an old server without the lookup falls back to filtering geo`() = runTest {
        val near = assetDto(1, 10).copy(lat = 40.4168, lon = -3.7038)
        val far = assetDto(2, 20).copy(lat = 41.3874, lon = 2.1686)
        val api = FakePhotosApi().apply {
            placeAssetsErrorStatus = 404
            geoResult = listOf(near, far, assetDto(3, 30))
        }
        val repo = buildRepository(api = api)
        assertEquals(listOf(1L), repo.placeAssets(places[0]).map { it.id })
        assertEquals(1, api.geoCalls)
    }

    @Test
    fun `other lookup errors are not hidden by the fallback`() = runTest {
        val api = FakePhotosApi().apply { placeAssetsErrorStatus = 500 }
        val repo = buildRepository(api = api)
        try {
            repo.placeAssets(places[0])
            fail("expected the 500")
        } catch (e: HttpException) {
            assertEquals(500, e.code())
        }
        assertEquals(0, api.geoCalls)
    }
}
