package org.kodein.arch.vie.timemachine.server.ui.inspector

import org.kodein.arch.vie.timemachine.protocol.TimeMachineClientMessage
import org.kodein.arch.vie.timemachine.protocol.TimeMachineSequence
import org.kodein.arch.vie.timemachine.server.core.TimeMachineState
import org.kodein.arch.vie.timemachine.server.model.Row
import org.kodein.arch.vie.timemachine.server.model.ViewModelRecord
import org.kodein.arch.vie.timemachine.server.ui.json.DiffOp
import org.kodein.arch.vie.timemachine.server.ui.json.diffJson
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentSkipListMap
import kotlin.uuid.Uuid


/**
 * What a Model row shows as `Δ`: the differences from the Model observed [previous]. [compared] is
 * `false` when either of the two came without its JSON: [ops] is then empty for want of two documents
 * to compare, which says nothing of the two Models.
 */
internal data class ModelDiff(val previous: TimeMachineSequence, val ops: List<DiffOp>, val compared: Boolean = true) {

    /**
     * The two Models were compared and are equal. With nothing lost between them, an `update {}` gave the
     * ViewModel the Model it already had: the probe reports it, as it reports every Model, while the view
     * never sees it, since the ViewModel's model flow conflates. [previous] is only the Model before this
     * one among the rows retained, though: where observations were dropped or are missing between the
     * two, a Model that differed may lie there.
     */
    val unchanged: Boolean get() = compared && ops.isEmpty()
}

/**
 * The differences of the Model observed at [sequence] in [vm] from the Model observed before it, among
 * the rows [vm] retains: `null` when there is none, because none was observed or it was evicted. It has
 * no op, and was not [compared][ModelDiff.compared], when either of the two came without its JSON. The
 * Model at [sequence] is its row, or [ViewModelRecord.currentModel] when that one was never placed for
 * being too heavy.
 */
internal fun modelDiff(vm: ViewModelRecord, sequence: TimeMachineSequence): ModelDiff? =
    vm.previousModel(sequence)?.let { diffFrom(vm, it, sequence) }

private fun diffFrom(vm: ViewModelRecord, previous: Row, sequence: TimeMachineSequence): ModelDiff {
    val old = previous.observation?.asJson
    val new = (vm.row(sequence)?.observation ?: vm.currentModel?.takeIf { it.sequence == sequence }?.value)?.asJson
    return if (old != null && new != null) ModelDiff(previous.sequence, diffJson(old, new))
    else ModelDiff(previous.sequence, emptyList(), compared = false)
}

private val Row.observation get() = (message as? TimeMachineClientMessage.Observed)?.observation

/**
 * The [modelDiff]s the panes ask for, one cache for all of them: the Timeline, the Detail tab and the
 * pinned Model show the same diffs, computed once by whichever pane asks first. It lives as long as its
 * inspector.
 *
 * An entry is a diff computed against one previous Model, given back only while that one is still the
 * previous Model of its row in the record asked about: what a pane shows is always [modelDiff] of the
 * state it projects, and a previous Model evicted since, or a late one placed between the two, is never
 * hidden by an older entry. [retain] drops the entries a state no longer needs; each projection that
 * reads the cache calls it first.
 *
 * The projections of several panes run at once on the compute dispatcher, so it is thread-safe. Two that
 * miss the same diff both compute it, and the last one is kept.
 */
internal class ModelDiffs {

    /** By ViewModel, then by the sequence of the Model's row. */
    private val byViewModel = ConcurrentHashMap<Uuid, ConcurrentSkipListMap<TimeMachineSequence, ModelDiff>>()

    /** [modelDiff] of [vm] at [sequence], from the cache while it holds. */
    fun of(vm: ViewModelRecord, sequence: TimeMachineSequence): ModelDiff? {
        val previous = vm.previousModel(sequence) ?: return null
        val diffs = byViewModel.getOrPut(vm.id) { ConcurrentSkipListMap() }
        diffs[sequence]?.takeIf { it.previous == previous.sequence }?.let { return it }
        return diffFrom(vm, previous, sequence).also { diffs[sequence] = it }
    }

    /**
     * Drops the entries [state] no longer needs: all those of a ViewModel it does not hold or that retains
     * no row, and those of the rows its bounds evicted. Bounds evict a ViewModel's oldest rows first, so
     * these are the entries before its oldest retained row.
     */
    fun retain(state: TimeMachineState) {
        val held = HashMap<Uuid, ViewModelRecord>()
        for (session in state.sessions.values) held.putAll(session.viewModels)
        byViewModel.entries.removeIf { (id, diffs) ->
            val oldest = held[id]?.rows?.firstOrNull()?.sequence
            if (oldest != null) diffs.headMap(oldest).clear()
            oldest == null
        }
    }

    /** The sequences of the rows of ViewModel [viewModelId] whose diff is kept. */
    fun cachedRows(viewModelId: Uuid): Set<TimeMachineSequence> = byViewModel[viewModelId]?.keys?.toSet().orEmpty()
}
