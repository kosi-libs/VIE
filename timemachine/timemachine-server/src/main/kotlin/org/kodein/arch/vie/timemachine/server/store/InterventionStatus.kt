package org.kodein.arch.vie.timemachine.server.store

import org.kodein.arch.vie.timemachine.protocol.TimeMachineInterventionResult
import org.kodein.arch.vie.timemachine.protocol.TimeMachineSequence


/** Where an [Intervention] stands. Eviction never changes it. */
sealed interface InterventionStatus {

    /** The session was disconnected: nothing was sent. */
    data object NotSent : InterventionStatus

    /**
     * The object entered the ViewModel, as the row at [sequence] shows. That row may have been
     * evicted since: see [ViewModelRecord.holds].
     */
    data class Succeeded(val sequence: TimeMachineSequence) : InterventionStatus

    /** The probe refused it. */
    data class Failed(val failure: TimeMachineInterventionResult.Failure) : InterventionStatus

    /** Neither a tagged row nor a refusal yet, and the deadline has not passed. */
    data object Pending : InterventionStatus

    /**
     * The probe accepted it, but no tagged row arrived before the deadline: the ViewModel may have
     * been closed first.
     */
    data object AcceptedNotObserved : InterventionStatus

    /** Neither a result nor a tagged row before the deadline. */
    data object TimedOut : InterventionStatus
}
