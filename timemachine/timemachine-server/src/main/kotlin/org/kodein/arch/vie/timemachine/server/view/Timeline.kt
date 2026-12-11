package org.kodein.arch.vie.timemachine.server.view

import org.kodein.arch.vie.timemachine.server.core.TimeMachineState
import kotlin.uuid.Uuid


/**
 * The timeline of ViewModel [viewModelId] in session [sessionId]: [TimelineEntry.HistoryUnavailable],
 * then [TimelineEntry.Evicted], at the top; then the rows by sequence, with a
 * [TimelineEntry.PossiblyIncomplete] in position at each missing range that overlaps the
 * ViewModel's alive span and lies either below the first row it ever had, where an unseen start
 * may have been lost, or above its oldest retained row: what lies in between is covered by
 * [TimelineEntry.Evicted]. Empty for an unknown session or ViewModel.
 */
fun TimeMachineState.timeline(sessionId: Uuid, viewModelId: Uuid): List<TimelineEntry> {
    val session = sessions[sessionId] ?: return emptyList()
    val vm = session.viewModels[viewModelId] ?: return emptyList()
    val span = vm.aliveSpan(session.sequences)
    val first = vm.firstSequence
    val oldest = vm.rows.firstOrNull()?.sequence
    // A range never holds the first sequence, which was received: it lies wholly below or above it.
    val markers = if (span == null || first == null) emptyList()
    else session.sequences.missing.filter {
        it.start <= span.endInclusive && it.endInclusive >= span.start && (it.endInclusive < first || (oldest != null && it.start > oldest))
    }
    return buildList {
        if (vm.historyUnavailable(session.sequences)) add(TimelineEntry.HistoryUnavailable)
        if (vm.evictedCount > 0) add(TimelineEntry.Evicted(vm.evictedCount))
        var next = 0
        for (row in vm.rows) {
            while (next < markers.size && markers[next].start < row.sequence) add(TimelineEntry.PossiblyIncomplete(markers[next++]))
            add(TimelineEntry.Message(row))
        }
        while (next < markers.size) add(TimelineEntry.PossiblyIncomplete(markers[next++]))
    }
}
