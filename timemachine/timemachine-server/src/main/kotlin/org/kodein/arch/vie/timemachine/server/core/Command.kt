package org.kodein.arch.vie.timemachine.server.core

import org.kodein.arch.vie.timemachine.protocol.TimeMachineServerMessage
import org.kodein.arch.vie.timemachine.server.model.ConnectionId
import kotlin.uuid.Uuid


/** What the core asks for: a [TransportCommand], or a deadline the store runs itself. */
sealed interface Command {

    /** Sends [message] on [connection], after everything sent on it before. */
    data class Send(val connection: ConnectionId, val message: TimeMachineServerMessage) : TransportCommand

    /** Closes [connection], after everything sent on it before. */
    data class Close(val connection: ConnectionId) : TransportCommand

    /**
     * Starts the deadline of intervention [requestId]: once the store's intervention timeout has
     * passed, it posts a [TimeMachineEvent.DeadlinePassed].
     */
    data class StartDeadline(val requestId: Uuid) : Command
}

/** What the store hands the transport to do. */
sealed interface TransportCommand : Command
