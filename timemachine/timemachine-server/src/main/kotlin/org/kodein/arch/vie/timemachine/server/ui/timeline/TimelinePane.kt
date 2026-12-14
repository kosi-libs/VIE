package org.kodein.arch.vie.timemachine.server.ui.timeline

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.kodein.arch.vie.VIE
import org.kodein.arch.vie.timemachine.protocol.TimeMachineClientMessage
import org.kodein.arch.vie.timemachine.protocol.TimeMachineSequence
import org.kodein.arch.vie.timemachine.protocol.VIEObjectKind
import org.kodein.arch.vie.timemachine.protocol.VIEObservation
import org.kodein.arch.vie.timemachine.protocol.VIEViewModelInfo
import org.kodein.arch.vie.timemachine.server.core.TimeMachineState
import org.kodein.arch.vie.timemachine.server.model.Row
import org.kodein.arch.vie.timemachine.server.model.SessionRecord
import org.kodein.arch.vie.timemachine.server.model.ViewModelRecord
import org.kodein.arch.vie.timemachine.server.ui.common.interventionNumber
import org.kodein.arch.vie.timemachine.server.ui.common.shortSessionId
import org.kodein.arch.vie.timemachine.server.ui.common.shortViewModelId
import org.kodein.arch.vie.timemachine.server.ui.common.viewModelLabel
import org.kodein.arch.vie.timemachine.server.ui.inspector.Inspector
import org.kodein.arch.vie.timemachine.server.ui.inspector.InspectorScope
import org.kodein.arch.vie.timemachine.server.ui.inspector.ModelDiff
import org.kodein.arch.vie.timemachine.server.ui.inspector.ModelDiffs
import org.kodein.arch.vie.timemachine.server.ui.inspector.Pane
import org.kodein.arch.vie.timemachine.server.ui.inspector.PaneViewModel
import org.kodein.arch.vie.timemachine.server.ui.inspector.Selection
import org.kodein.arch.vie.timemachine.server.ui.inspector.ViewModelStatus
import org.kodein.arch.vie.timemachine.server.ui.inspector.key
import org.kodein.arch.vie.timemachine.server.ui.inspector.viewModelStatus
import org.kodein.arch.vie.timemachine.server.ui.inspector.whileShown
import org.kodein.arch.vie.timemachine.server.ui.rightpane.composer.canIntervene
import org.kodein.arch.vie.timemachine.server.view.SessionTimelineEntry
import org.kodein.arch.vie.timemachine.server.view.TimelineEntry
import org.kodein.arch.vie.timemachine.server.view.sessionTimeline
import org.kodein.arch.vie.timemachine.server.view.timeline
import org.kodein.arch.vie.timemachine.server.view.timelineEntry
import kotlin.time.Instant
import kotlin.uuid.Uuid


internal interface TimelineVIE : VIE<TimelineVIE.Model, TimelineVIE.Intent, VIE.NoSignal> {

    /**
     * What the developer sets in the pane.
     *
     * @property expanded The rows shown in full.
     */
    data class Controls(
        val filter: TimelineFilter = TimelineFilter(),
        val follow: FollowState = FollowState.Following,
        val expanded: Set<TimeMachineSequence> = emptySet(),
    )

    data class Model(val controls: Controls = Controls(), val projection: TimelineProjection = TimelineProjection()) : VIE.Model

    sealed interface Intent : VIE.Intent {
        data class ToggleKind(val kind: VIEObjectKind) : Intent
        data class SetIntervenedOnly(val intervenedOnly: Boolean) : Intent
        data class SetQuery(val query: String) : Intent
        data object ClearFilters : Intent

        /** The developer scrolled away from the end. */
        data object ScrolledAway : Intent

        /** The "N new" pill was pressed, or the list was scrolled to the end. */
        data object Resume : Intent
        data class ToggleExpanded(val sequence: TimeMachineSequence) : Intent
        data class SelectRow(val sequence: TimeMachineSequence) : Intent

        /** The arrow keys: the observation [delta] places after the selected one, in the filtered list. */
        data class Step(val delta: Int) : Intent

        /** Edit & intervene on a row. */
        data class ComposeFrom(val sequence: TimeMachineSequence) : Intent

        /** The row's ViewModel chip in a session scope: its own timeline, with the row selected. */
        data class OpenViewModel(val viewModelId: Uuid, val sequence: TimeMachineSequence) : Intent

        /** The "selected row is hidden by filters" chip: clears the filters that hide it. */
        data object ShowSelectedRow : Intent
    }
}

/**
 * @property total How many rows (observations, bookends and drop reports) the scope retains, whatever the filter hides:
 *   none, and the timeline is empty, whatever markers it carries.
 * @property hidden How many observations the filter hides.
 * @property selectedHidden Whether the selected row is retained but hidden by the filters.
 * @property kindCounts How many observations of each kind the scope retains, whatever the filter hides.
 * @property intervenedCount How many of those observations were sent by the inspector.
 * @property lastSequence The highest sequence the scope retains, whatever the filter hides: where a pause begins.
 * @property newCount While paused, how many rows of [items] came after the pause began: the filters decide which
 *   count, as they stand now. None while following.
 */
internal data class TimelineProjection(
    val header: TimelineHeader? = null,
    val items: List<TimelineItem> = emptyList(),
    val total: Int = 0,
    val hidden: Int = 0,
    val filterActive: Boolean = false,
    val selectedRow: TimeMachineSequence? = null,
    val selectedHidden: Boolean = false,
    val kindCounts: Map<VIEObjectKind, Int> = emptyMap(),
    val intervenedCount: Int = 0,
    val lastSequence: TimeMachineSequence? = null,
    val newCount: Int = 0,
)

internal sealed interface TimelineHeader {

    /**
     * @property info `null` while it is unknown.
     * @property since When it started, or when the inspector first heard of it when [startSeen] is `false`.
     */
    data class ViewModel(
        val id: Uuid,
        val shortId: String,
        val status: ViewModelStatus,
        val info: VIEViewModelInfo?,
        val since: Instant,
        val startSeen: Boolean,
        val closedAt: Instant?,
    ) : TimelineHeader

    data class Session(
        val id: Uuid,
        val name: String,
        val shortId: String,
        val connected: Boolean,
        val viewModelCount: Int,
    ) : TimelineHeader
}

/**
 * One entry of the filtered list.
 *
 * @property key Identifies it in the list, stable across publications.
 * @property diff For a Model row whose previous Model is retained.
 * @property interventionNumber For an intervened observation, its number within its ViewModel.
 * @property snippet Under a query, the text that matched, trimmed to bring the hit into view.
 * @property source In a session scope, the ViewModel the row belongs to, as the `[180]` column names it.
 * @property canIntervene Whether Edit & intervene is open on it, by the composer's own rule:
 *   `canIntervene(session, vm, observation)`.
 */
internal data class TimelineItem(
    val key: String,
    val entry: SessionTimelineEntry,
    val diff: ModelDiff? = null,
    val interventionNumber: Int? = null,
    val snippet: String? = null,
    val source: String? = null,
    val canIntervene: Boolean = false,
) {
    val row: Row? get() = ((entry as? SessionTimelineEntry.Scoped)?.entry as? TimelineEntry.Message)?.row

    val sequence: TimeMachineSequence? get() = row?.sequence

    val observation: VIEObservation? get() = (row?.message as? TimeMachineClientMessage.Observed)?.observation
}

private fun SessionTimelineEntry.key(): String = when (this) {
    is SessionTimelineEntry.Scoped -> when (val e = entry) {
        is TimelineEntry.Message -> "r${e.row.sequence}"
        TimelineEntry.HistoryUnavailable -> "history-unavailable:$viewModelId"
        is TimelineEntry.Evicted -> "evicted:$viewModelId"
        is TimelineEntry.PossiblyIncomplete -> "incomplete:${e.range.start}"
    }
    is SessionTimelineEntry.Shared -> "incomplete:${entry.range.start}"
    is SessionTimelineEntry.Divider -> "divider:$span:$kind"
}

/**
 * Projects the Timeline of one scope. Its JSON text cache belongs to it, and lives as long as the pane is
 * shown; the Model diffs are the inspector's [diffs], shared with the other panes.
 */
internal class TimelineProjector(private val scope: InspectorScope, private val diffs: ModelDiffs) {

    /** Each row's JSON text, `null` for a row without any. */
    private val jsonText = LinkedHashMap<TimeMachineSequence, String?>()

    /** The rows whose JSON text is cached. */
    val cachedRows: Set<TimeMachineSequence> get() = jsonText.keys.toSet()

    /**
     * The timeline of [state] under [filter], with [follow] for what is new. These two are all that the projection
     * reads of the controls: what is expanded is the view's, and is no input of this.
     */
    fun project(state: TimeMachineState, selection: Selection, filter: TimelineFilter, follow: FollowState): TimelineProjection {
        val session = state.sessions[scope.sessionId]
        val vm = (scope as? InspectorScope.ViewModel)?.let { session?.viewModels?.get(it.viewModelId) }
        if (session == null || (scope is InspectorScope.ViewModel && vm == null)) return TimelineProjection()

        val entries = when (scope) {
            is InspectorScope.Session -> state.sessionTimeline(scope.sessionId)
            is InspectorScope.ViewModel -> state.timeline(scope.sessionId, scope.viewModelId).map { SessionTimelineEntry.Scoped(scope.viewModelId, it) }
        }
        val rows = entries.mapNotNull { ((it as? SessionTimelineEntry.Scoped)?.entry as? TimelineEntry.Message)?.row }
        trim(rows)
        diffs.retain(state)

        val filtered = filter.apply(entries, { it.timelineEntry }, ::json)
        val query = filter.query
        val items = filtered.items.map { item(session, it, query) }
        val selected = selection.row
        val observations = rows.mapNotNull { (it.message as? TimeMachineClientMessage.Observed)?.observation }
        return TimelineProjection(
            header = header(session, vm),
            items = items,
            total = rows.size,
            hidden = filtered.hidden,
            filterActive = filtered.active,
            selectedRow = selected,
            selectedHidden = selected != null && rows.any { it.sequence == selected } && items.none { it.sequence == selected },
            kindCounts = observations.groupingBy { it.kind }.eachCount(),
            intervenedCount = observations.count { it.interventionId != null },
            lastSequence = rows.maxOfOrNull { it.sequence },
            newCount = when (follow) {
                FollowState.Following -> 0
                is FollowState.Paused -> items.count { item -> item.sequence?.let { follow.after == null || it > follow.after } ?: false }
            },
        )
    }

    private fun header(session: SessionRecord, vm: ViewModelRecord?): TimelineHeader =
        if (vm == null) TimelineHeader.Session(session.id, session.session.name, shortSessionId(session.id), session.isConnected, session.viewModels.size)
        else TimelineHeader.ViewModel(
            id = vm.id,
            shortId = shortViewModelId(vm.id),
            status = viewModelStatus(session, vm),
            info = vm.info,
            since = vm.startedAt ?: vm.firstSeenAt,
            startSeen = vm.startedAt != null,
            closedAt = vm.closedAt,
        )

    private fun item(session: SessionRecord, entry: SessionTimelineEntry, query: String): TimelineItem {
        val scoped = entry as? SessionTimelineEntry.Scoped
        val row = (scoped?.entry as? TimelineEntry.Message)?.row
        val observation = (row?.message as? TimeMachineClientMessage.Observed)?.observation
        val vm = scoped?.let { session.viewModels[it.viewModelId] }
        val source = if (scope is InspectorScope.Session && vm != null) vm.label() else null
        if (scoped == null || row == null || observation == null) return TimelineItem(entry.key(), entry, source = source)
        return TimelineItem(
            key = entry.key(),
            entry = entry,
            diff = if (vm != null && observation.kind == VIEObjectKind.Model) diffs.of(vm, row.sequence) else null,
            interventionNumber = observation.interventionId?.let { vm?.interventionNumber(it) },
            source = source,
            canIntervene = canIntervene(session, vm, observation),
            snippet = if (query.isEmpty()) null else listOfNotNull(observation.asString, json(row)).firstOrNull { it.contains(query, ignoreCase = true) }?.let { searchSnippet(it, query) },
        )
    }

    private fun ViewModelRecord.label(): String = viewModelLabel(info?.typeName, id)

    private fun json(row: Row): String? {
        val sequence = row.sequence
        if (sequence in jsonText) return jsonText[sequence]
        return (row.message as? TimeMachineClientMessage.Observed)?.observation?.asJson?.toString().also { jsonText[sequence] = it }
    }

    /** Drops the JSON texts of the rows the store no longer retains. */
    private fun trim(retained: List<Row>) {
        val sequences = retained.mapTo(HashSet()) { it.sequence }
        jsonText.keys.retainAll(sequences)
    }
}

/** What a timeline is projected from: the store, the selection, and of the controls only what [TimelineProjector.project] reads. */
internal data class TimelineInputs(val state: TimeMachineState, val selection: Selection, val filter: TimelineFilter, val follow: FollowState)

/**
 * The inputs of a timeline's projection, given the pane's [controls]. A change of the controls that is neither the
 * filter nor following, as expanding a row is, is not a change of the inputs: the projection does not run for it,
 * and it filters, counts and builds an item for every row of the timeline.
 */
internal fun Inspector.timelineInputs(controls: Flow<TimelineVIE.Controls>): Flow<TimelineInputs> = combine(
    store.state,
    selection.state,
    controls.map { it.filter to it.follow }.distinctUntilChanged(),
) { state, selection, (filter, follow) -> TimelineInputs(state, selection.resolvedIn(state), filter, follow) }

/**
 * The Timeline of one scope. Unlike the other panes, it starts without a projection: projecting a
 * timeline diffs every Model row it retains, which is not the main thread's to do, so its view draws
 * its bars over no row until the first projection lands.
 */
internal class TimelineVM(
    private val inspector: Inspector,
    private val scope: InspectorScope,
) : TimelineVIE, PaneViewModel<TimelineVIE.Model, TimelineVIE.Intent, VIE.NoSignal>(TimelineVIE.Model()) {

    init {
        project(
            inspector.whileShown(key(scope), inspector.timelineInputs(modelFlow.map { it.controls })) {
                val projector = TimelineProjector(scope, inspector.modelDiffs);
                { (state, selection, filter, follow) -> projector.project(state, selection, filter, follow) }
            },
        ) { copy(projection = it) }
    }

    override suspend fun process(intent: TimelineVIE.Intent) {
        when (intent) {
            is TimelineVIE.Intent.ToggleKind -> filter { copy(kinds = if (intent.kind in kinds) kinds - intent.kind else kinds + intent.kind) }
            is TimelineVIE.Intent.SetIntervenedOnly -> filter { copy(intervenedOnly = intent.intervenedOnly) }
            is TimelineVIE.Intent.SetQuery -> filter { copy(query = intent.query) }
            TimelineVIE.Intent.ClearFilters -> filter { TimelineFilter() }
            // The pause begins at the last row of the projection the developer was looking at.
            TimelineVIE.Intent.ScrolledAway -> update { copy(controls = controls.copy(follow = controls.follow.scrolledAway(projection.lastSequence))) }
            TimelineVIE.Intent.Resume -> controls { copy(follow = follow.resumed()) }
            is TimelineVIE.Intent.ToggleExpanded ->
                controls { copy(expanded = if (intent.sequence in expanded) expanded - intent.sequence else expanded + intent.sequence) }
            is TimelineVIE.Intent.SelectRow -> inspector.selection.selectRow(intent.sequence)
            is TimelineVIE.Intent.Step -> step(intent.delta)
            is TimelineVIE.Intent.ComposeFrom -> composeFrom(intent.sequence)
            is TimelineVIE.Intent.OpenViewModel ->
                inspector.selection.selectRowIn(InspectorScope.ViewModel(scope.sessionId, intent.viewModelId), intent.sequence)
            TimelineVIE.Intent.ShowSelectedRow -> showSelectedRow()
        }
    }

    private suspend fun controls(change: TimelineVIE.Controls.() -> TimelineVIE.Controls) = update { copy(controls = controls.change()) }

    private suspend fun filter(change: TimelineFilter.() -> TimelineFilter) = controls { copy(filter = filter.change()) }

    /**
     * Read from the holder's current value, so held keys never race: a first press selects the first
     * observation (the last, going up), and the ends stop.
     *
     * Only the observations are steps. A bookend or a drop report has a sequence too, but it draws no
     * selection, a click does not select it, and the Detail tab has nothing to say of it.
     */
    private fun step(delta: Int) {
        val rows = model.projection.items.filter { it.observation != null }.mapNotNull { it.sequence }
        if (rows.isEmpty()) return
        val current = inspector.selection.state.value.row?.let(rows::indexOf)?.takeIf { it >= 0 }
        val next = when {
            current != null -> (current + delta).coerceIn(rows.indices)
            delta > 0 -> 0
            else -> rows.lastIndex
        }
        inspector.selection.selectRow(rows[next])
    }

    private fun composeFrom(sequence: TimeMachineSequence) {
        val item = model.projection.items.firstOrNull { it.sequence == sequence }?.takeIf { it.canIntervene } ?: return
        val observation = item.observation ?: return
        val viewModelId = (item.entry as? SessionTimelineEntry.Scoped)?.viewModelId ?: return
        inspector.selection.selectRow(sequence)
        inspector.selection.composeFrom(viewModelId, observation)
    }

    private suspend fun showSelectedRow() {
        val sequence = inspector.selection.state.value.row ?: return
        val state = inspector.store.state.value
        val row = state.sessions[scope.sessionId]?.viewModels?.values?.firstNotNullOfOrNull { it.row(sequence) } ?: return
        val observation = (row.message as? TimeMachineClientMessage.Observed)?.observation ?: return
        // Showing a row is going to it, which leaves the end of the list: following is paused, as a scroll
        // away from the end pauses it. Left on, it would take the list back to the end as the filters lift.
        update {
            copy(
                controls = controls.copy(
                    filter = controls.filter.showing(observation) { observation.asJson?.toString() },
                    follow = controls.follow.scrolledAway(projection.lastSequence),
                ),
            )
        }
    }

    companion object {
        fun key(scope: InspectorScope): String = "timeline:${scope.key}"
    }
}

internal fun Inspector.timelinePane(scope: InspectorScope) = Pane(TimelineVM.key(scope), scope) { TimelineVM(this, scope) }
