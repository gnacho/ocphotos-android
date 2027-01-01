package app.ocphotos.ui

import app.ocphotos.data.session.Session
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SessionGateTest {

    private val session = Session("https://cloud.example", "ana", "tok")

    @Test
    fun `gate stays loading until the stored session has been read`() = runTest {
        val stored = MutableSharedFlow<Session?>()
        val seen = mutableListOf<SessionGate>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            sessionGate(stored).toList(seen)
        }

        assertEquals(listOf(SessionGate.Loading), seen)

        stored.emit(session)
        stored.emit(null)
        job.cancel()

        assertEquals(
            listOf(SessionGate.Loading, SessionGate.SignedIn(session), SessionGate.SignedOut),
            seen,
        )
    }
}
