package org.kodein.arch.vie.timemachine.server.model

import org.kodein.arch.vie.timemachine.protocol.TimeMachineConnection


/** Who can connect to the inspector's listener. */
enum class Reach {

    /** This computer only: the listener is bound to its loopback addresses. */
    ThisComputer,

    /**
     * Whoever can route to this computer: the listener is bound to every network interface, over IPv4
     * and, where the computer has it, IPv6.
     */
    Network,
}

/** The ports the developer may ask the inspector to listen on: those a process needs no privilege for. */
val UserPorts: IntRange = 1024..65535

/** The state of the inspector's WebSocket listener. */
sealed interface ListenerState {

    /**
     * The listener is starting.
     *
     * @property port The port it tries.
     * @property reach Who will be able to connect.
     */
    data class Starting(val port: Int = TimeMachineConnection.port, val reach: Reach = Reach.ThisComputer) : ListenerState

    /**
     * @property refused The last change of reach or of port that was asked for and could not be made, the
     *   listener having gone back to what [reach] and [port] say.
     */
    data class Listening(val port: Int, val reach: Reach = Reach.ThisComputer, val refused: Refused? = null) : ListenerState

    /**
     * The listener did not start.
     *
     * @property reason What stopped it, as far as the developer can act on it.
     * @property message What the failure says of itself.
     * @property port The port it tried.
     * @property reach Who could have connected.
     */
    data class Failed(
        val reason: Reason,
        val message: String,
        val port: Int = TimeMachineConnection.port,
        val reach: Reach = Reach.ThisComputer,
    ) : ListenerState {

        enum class Reason {

            /** Its port is already bound: another program listens on it. */
            PortInUse,

            /** Anything else: only [message] tells. */
            Other,
        }
    }

    /** A change that could not be made: what was asked for, and why it was not, as [Failed] says it. */
    data class Refused(val port: Int, val reach: Reach, val reason: Failed.Reason, val message: String)
}
