package org.kodein.arch.vie.timemachine.server.model

/** The state of the inspector's WebSocket listener. */
sealed interface ListenerState {
    data object Starting : ListenerState
    data class Listening(val port: Int) : ListenerState

    /**
     * The listener did not start.
     *
     * @property reason What stopped it, as far as the developer can act on it.
     * @property message What the failure says of itself.
     */
    data class Failed(val reason: Reason, val message: String) : ListenerState {

        enum class Reason {

            /** Its port is already bound: another program listens on it. */
            PortInUse,

            /** Anything else: only [message] tells. */
            Other,
        }
    }
}
