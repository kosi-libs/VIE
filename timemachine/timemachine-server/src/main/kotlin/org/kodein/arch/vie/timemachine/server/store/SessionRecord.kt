package org.kodein.arch.vie.timemachine.server.store

import org.kodein.arch.vie.timemachine.protocol.TimeMachineSession
import kotlin.time.Instant
import kotlin.uuid.Uuid


/**
 * A probe's session, as the inspector knows it.
 *
 * @property connection The session's current connection, `null` while it is disconnected. Requests
 *   to the probe always go there.
 * @property connections One span per accepted `Hello`, oldest first; never empty. Unbounded only in
 *   reconnects.
 * @property viewModels Its ViewModels, in first-seen order.
 * @property cleared The ViewModels a clear removed. A later message naming one of them still
 *   updates [sequences], so it opens no false missing range, and is otherwise ignored.
 * @property interventionIndex The ViewModel each intervention was asked of, by request identifier.
 *   Loses an entry when its ViewModel is cleared.
 */
data class SessionRecord(
    val session: TimeMachineSession,
    val connection: ConnectionId?,
    val connections: List<ConnectionSpan>,
    val sequences: SequenceLedger = SequenceLedger(),
    val viewModels: Map<Uuid, ViewModelRecord> = emptyMap(),
    val cleared: Set<Uuid> = emptySet(),
    val interventionIndex: Map<Uuid, Uuid> = emptyMap(),
) {
    val id: Uuid get() = session.id

    val isConnected: Boolean get() = connection != null

    /** When the latest connection was accepted. */
    val connectedAt: Instant get() = connections.last().connected.at

    /** When the latest connection was lost, `null` while it is alive. */
    val disconnectedAt: Instant? get() = connections.last().disconnected?.at

    /** The sum of its ViewModels' activity over the 30 s ending at [now], oldest bucket first. */
    fun sparkline(now: Instant): List<Int> =
        viewModels.values.map { it.sparkline(now) }.reduceOrNull { a, b -> a.zip(b) { x, y -> x + y } } ?: List(ActivityBuckets) { 0 }
}
