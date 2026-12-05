package com.repostzap.core.session

import com.repostzap.core.model.ConnectedSessionInfo
import com.repostzap.core.model.SessionConnectionState
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

interface SessionStateRepository {
    fun observeSession(): Flow<ConnectedSessionInfo>
    suspend fun markConnected(accountHandle: String?, isDemoMode: Boolean = false)
    suspend fun markDisconnected()
    suspend fun markExpired()
}

@Singleton
class InMemorySessionStateRepository @Inject constructor() : SessionStateRepository {
    private val state = MutableStateFlow(
        ConnectedSessionInfo(
            state = SessionConnectionState.DISCONNECTED,
            accountHandle = null,
            isDemoMode = false,
        ),
    )

    override fun observeSession(): Flow<ConnectedSessionInfo> = state.asStateFlow()

    override suspend fun markConnected(accountHandle: String?, isDemoMode: Boolean) {
        state.update {
            ConnectedSessionInfo(
                state = SessionConnectionState.CONNECTED,
                accountHandle = accountHandle,
                isDemoMode = isDemoMode,
            )
        }
    }

    override suspend fun markDisconnected() {
        state.update {
            ConnectedSessionInfo(
                state = SessionConnectionState.DISCONNECTED,
                accountHandle = null,
                isDemoMode = false,
            )
        }
    }

    override suspend fun markExpired() {
        state.update { current ->
            current.copy(state = SessionConnectionState.EXPIRED)
        }
    }
}
