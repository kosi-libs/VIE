package org.kodein.arch.vie.timemachine.server.store

import org.kodein.arch.vie.timemachine.protocol.TimeMachineSequence
import org.kodein.arch.vie.timemachine.protocol.TimeMachineTimelineMessage


/**
 * A timeline message placed in its ViewModel's timeline, and the length, in characters, of the
 * frame that carried it.
 */
data class Row(val message: TimeMachineTimelineMessage, val length: Int) {
    val sequence: TimeMachineSequence get() = message.sequence
}
