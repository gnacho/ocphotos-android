package app.ocphotos.data.repo

import app.ocphotos.R
import app.ocphotos.data.session.Session
import app.ocphotos.testutil.FakePhotosApi
import app.ocphotos.testutil.assetDto
import app.ocphotos.testutil.buildRepository
import app.ocphotos.testutil.httpError
import app.ocphotos.util.UiError
import app.ocphotos.util.friendlyError
import app.ocphotos.util.isUnauthorized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

// #35: a device kept showing a months-old library because every sync answered 401 and
// nothing treated that differently from a transient server error.
@OptIn(ExperimentalCoroutinesApi::class)
class UnauthorizedTest {

    @Test
    fun `401 and 403 are credential problems, other statuses are not`() {
        assertTrue(isUnauthorized(httpError(401)))
        assertTrue(isUnauthorized(httpError(403)))
        assertFalse(isUnauthorized(httpError(500)))
        assertFalse(isUnauthorized(httpError(404)))
        assertFalse(isUnauthorized(IOException("offline")))
    }

    @Test
    fun `a rejected credential is not reported as a server error`() {
        assertEquals(UiError(R.string.error_unauthorized), friendlyError(httpError(401)))
        // A genuine server fault still names the status, which is useful in a bug report.
        assertEquals(UiError(R.string.error_server, "500"), friendlyError(httpError(500)))
    }

    @Test
    fun `a 401 sync marks the session as rejected`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply { failAssetsWithStatus = 401 }
        val repo = buildRepository(api)

        assertFalse(repo.unauthorized.value)
        runCatching { repo.sync() }
        assertTrue(repo.unauthorized.value)
        Dispatchers.resetMain()
    }

    @Test
    fun `a plain server failure does not claim the credentials are wrong`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply { failAssetsWithStatus = 500 }
        val repo = buildRepository(api)

        runCatching { repo.sync() }

        // Blaming the credentials here would push the user into a pointless re-login.
        assertFalse(repo.unauthorized.value)
        Dispatchers.resetMain()
    }

    @Test
    fun `signing in again clears the rejection`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply { failAssetsWithStatus = 401 }
        val repo = buildRepository(api)

        runCatching { repo.sync() }
        assertTrue(repo.unauthorized.value)

        repo.login(Session("https://test.example.com", "user", "new-token"))
        assertFalse(repo.unauthorized.value)
        Dispatchers.resetMain()
    }

    @Test
    fun `a successful sync clears a previous rejection`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val api = FakePhotosApi().apply { failAssetsWithStatus = 401 }
        val repo = buildRepository(api)

        runCatching { repo.sync() }
        assertTrue(repo.unauthorized.value)

        api.failAssetsWithStatus = null
        api.all.add(assetDto(1, 10))
        repo.sync()

        assertFalse(repo.unauthorized.value)
        Dispatchers.resetMain()
    }
}
