package org.kodein.arch.vie.timemachine.server.view

import org.kodein.arch.vie.timemachine.protocol.TimeMachineSequence
import org.kodein.arch.vie.timemachine.server.model.Limits
import org.kodein.arch.vie.timemachine.server.model.Row


/** One entry of a ViewModel's timeline, as the inspector shows it. */
sealed interface TimelineEntry {

    /** The ViewModel's history before the inspector heard of it is out of reach. */
    data object HistoryUnavailable : TimelineEntry

    /**
     * [count] rows are missing: the oldest ones, which the bounds removed, and any row heavier than
     * [Limits.maxChars], which was never placed wherever it sits. The gap is therefore not
     * necessarily above the first row shown.
     */
    data class Evicted(val count: Int) : TimelineEntry

    /** A row: a bookend, an observation or a drop report. */
    data class Message(val row: Row) : TimelineEntry

    /**
     * The session's sequences [range] were not received: in a ViewModel's timeline, while the ViewModel
     * was alive, so some may be its own; in the session's, whichever ViewModels were. Softer than a drop
     * report, which names its ViewModel.
     */
    data class PossiblyIncomplete(val range: ClosedRange<TimeMachineSequence>) : TimelineEntry
}
