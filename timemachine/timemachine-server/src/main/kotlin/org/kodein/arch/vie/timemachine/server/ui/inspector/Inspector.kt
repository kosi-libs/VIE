package org.kodein.arch.vie.timemachine.server.ui.inspector

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.kodein.arch.vie.timemachine.server.core.TimeMachineState
import org.kodein.arch.vie.timemachine.server.model.Reach
import org.kodein.arch.vie.timemachine.server.model.UserPorts
import org.kodein.arch.vie.timemachine.server.store.TimeMachineStore
import kotlin.time.Clock


/**
 * What lives and dies together with one [store]: its [selection] holder, the panes' [visibility],
 * the [viewModels] they live in, the dispatcher their projections run on, the clock, the
 * listener's controls, and the [modelDiffs] its panes share. It is provided at the window root through
 * [LocalInspector], and closed as a whole, so no ViewModel and no selection outlives the store it
 * reads. The ViewModels of a scope go sooner, with the scope: see [releaseDroppedScopes].
 *
 * @property compute `Dispatchers.Default` live, the test dispatcher in tests.
 * @property clock `Clock.System` live, a fixed or virtual-time clock in tests.
 * @property retry Listens again after a failure.
 * @property setReach Listens for another [Reach].
 * @param setPort Listens on another port.
 * @property addresses What another device may reach this computer at, each time it changes: the system's
 *   answer live, a fixed one in tests.
 */
internal class Inspector(
    val store: TimeMachineStore,
    val selection: InspectorSelection,
    val visibility: PaneVisibility,
    val viewModels: InspectorViewModels,
    val compute: CoroutineDispatcher,
    val clock: Clock,
    val retry: () -> Unit,
    val setReach: (Reach) -> Unit,
    setPort: (Int) -> Unit,
    val addresses: Flow<List<String>>,
) {

    private val listenOn = setPort

    /** The diffs of each Model from the one before it, shared by every pane that shows them. */
    val modelDiffs: ModelDiffs = ModelDiffs()

    /**
     * Listens on another [port], when it is one of [UserPorts]: the field that types it shows the rule,
     * and this applies it.
     */
    fun setPort(port: Int) {
        if (port in UserPorts) listenOn(port)
    }

    /** Clears every pane ViewModel, which cancels the collectors of the store they read. */
    fun close() {
        viewModels.clear()
    }
}

/**
 * What the store holds now, and the selection as it still holds it: what a pane's first model is
 * projected from, before any of its projections runs.
 */
internal fun Inspector.current(): Pair<TimeMachineState, Selection> {
    val state = store.state.value
    return state to selection.state.value.resolvedIn(state)
}

internal val LocalInspector: ProvidableCompositionLocal<Inspector> =
    staticCompositionLocalOf { error("No Inspector provided") }

/**
 * [inputs] projected while [key] is shown, on [Inspector.compute]. [projector] is called each time
 * the pane is shown, and gives the function that projects one input: whatever caches it closes over
 * live in that branch only, are touched by that one flow, need no lock, and are freed when the pane
 * is hidden.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun <In, Out> Inspector.whileShown(key: String, inputs: Flow<In>, projector: () -> (In) -> Out): Flow<Out> =
    visibility.shown(key).flatMapLatest { shown ->
        if (!shown) emptyFlow() else {
            val project = projector()
            inputs.conflate().map(project)
        }
    }.flowOn(compute)
