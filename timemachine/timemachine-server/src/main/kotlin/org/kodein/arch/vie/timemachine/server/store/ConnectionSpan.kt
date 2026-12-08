package org.kodein.arch.vie.timemachine.server.store

import org.kodein.arch.vie.timemachine.protocol.TimeMachineSequence
import kotlin.time.Instant


/**
 * One accepted connection of a session, as its timeline places it.
 *
 * @property disconnected `null` while it is the current connection, and also when the next `Hello`
 *   evicted it: the inspector never saw that disconnect, so the next span's [connected] is the only
 *   divider.
 */
data class ConnectionSpan(val connected: Edge, val disconnected: Edge? = null) {

    /**
     * @property at When the inspector accepted or lost the connection, on its own clock: not
     *   comparable with the display time of a row, read on the device's clock.
     * @property after The session's highest sequence at that moment, `null` before the first. Sequence
     *   is the only order: the rows above it were received after this point, on either connection, so
     *   a divider sorts right after it.
     */
    data class Edge(val at: Instant, val after: TimeMachineSequence?)
}
