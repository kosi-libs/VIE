package org.kodein.arch.vie.timemachine.server.model

/** The state of the inspector's WebSocket listener. */
sealed interface ListenerState {
    data object Starting : ListenerState
    data class Listening(val port: Int) : ListenerState
    data class Failed(val message: String) : ListenerState
}
