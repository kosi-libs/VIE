package org.kodein.arch.vie.timemachine.server.core

import org.kodein.arch.vie.timemachine.protocol.TimeMachineClientMessage
import org.kodein.arch.vie.timemachine.protocol.TimeMachineSequence
import org.kodein.arch.vie.timemachine.protocol.TimeMachineServerMessage
import org.kodein.arch.vie.timemachine.protocol.VIEObjectKind
import org.kodein.arch.vie.timemachine.server.model.ConnectionId
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.model.Release
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.json.JsonElement


/**
 * Every input of the store. Each one that depends on the clock carries the time it happened at as
 * `now`, so that [TimeMachineState.on] stays a pure function.
 */
sealed interface TimeMachineEvent {

    /** The first frame of [connection], decoded as a [TimeMachineClientMessage.Hello]. */
    data class HelloReceived(
        val connection: ConnectionId,
        val hello: TimeMachineClientMessage.Hello,
        val now: Instant,
    ) : TimeMachineEvent

    /**
     * A later frame of [connection].
     *
     * @property length The frame's length in characters: what the message weighs in its ViewModel's bound.
     */
    data class MessageReceived(
        val connection: ConnectionId,
        val message: TimeMachineClientMessage,
        val length: Int,
        val now: Instant,
    ) : TimeMachineEvent

    /**
     * A timeline frame of [connection] the inspector will never hold: it did not decode, or the core
     * threw on it. It is acknowledged all the same, so that its probe forgets it rather than waiting
     * on it; [sequence] enters its session's `SequenceLedger` as missing for good, even below its
     * floor or above its highest.
     */
    data class Skipped(
        val connection: ConnectionId,
        val sequence: TimeMachineSequence,
    ) : TimeMachineEvent

    /** [connection] ended, whoever ended it. */
    data class Disconnected(
        val connection: ConnectionId,
        val now: Instant,
    ) : TimeMachineEvent

    /** Removes a disconnected session, or only the closed ViewModels of a connected one. */
    data class ClearSession(val sessionId: Uuid) : TimeMachineEvent

    /** Removes every disconnected session. */
    data object ClearDisconnected : TimeMachineEvent

    /** Hides the rejection of [sessionId], now and after any later attempt. */
    data class DismissRejection(val sessionId: Uuid) : TimeMachineEvent

    /**
     * Asks ViewModel [viewModelId] of session [sessionId] to emit or receive an object, as a
     * [TimeMachineServerMessage.Intervene] carrying [requestId]. Nothing happens when the store no
     * longer holds that session or ViewModel.
     */
    data class Intervene(
        val sessionId: Uuid,
        val viewModelId: Uuid,
        val kind: VIEObjectKind,
        val typeName: String,
        val asJson: JsonElement,
        val requestId: Uuid,
        val now: Instant,
    ) : TimeMachineEvent

    /** The deadline of intervention [requestId] passed. */
    data class DeadlinePassed(val requestId: Uuid, val now: Instant) : TimeMachineEvent

    /** The WebSocket listener changed state. */
    data class ListenerChanged(val listener: ListenerState) : TimeMachineEvent

    /** The developer read why the last change of the listener was refused. */
    data object DismissRefusal : TimeMachineEvent

    /** A newer inspector than this one was released. */
    data class ReleaseFound(val release: Release) : TimeMachineEvent

    /** The developer read of the newer release. */
    data object DismissRelease : TimeMachineEvent
}
