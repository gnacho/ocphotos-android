package app.ocphotos.ui

import app.ocphotos.data.session.Session
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

/** What the root screen shows: nothing until the stored session is read, then login or the app (#92). */
sealed interface SessionGate {
    data object Loading : SessionGate
    data object SignedOut : SessionGate
    data class SignedIn(val session: Session) : SessionGate
}

fun sessionGate(session: Flow<Session?>): Flow<SessionGate> =
    session
        .map<Session?, SessionGate> { if (it == null) SessionGate.SignedOut else SessionGate.SignedIn(it) }
        .onStart { emit(SessionGate.Loading) }
