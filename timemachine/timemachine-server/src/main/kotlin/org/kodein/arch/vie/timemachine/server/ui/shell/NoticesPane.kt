package org.kodein.arch.vie.timemachine.server.ui.shell

import kotlinx.coroutines.flow.combine
import org.kodein.arch.vie.VIE
import org.kodein.arch.vie.timemachine.server.core.TimeMachineEvent
import org.kodein.arch.vie.timemachine.server.core.TimeMachineState
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.model.Reach
import org.kodein.arch.vie.timemachine.server.model.Release
import org.kodein.arch.vie.timemachine.server.ui.inspector.Inspector
import org.kodein.arch.vie.timemachine.server.ui.inspector.InspectorScope
import org.kodein.arch.vie.timemachine.server.ui.inspector.Pane
import org.kodein.arch.vie.timemachine.server.ui.inspector.PaneViewModel
import org.kodein.arch.vie.timemachine.server.ui.inspector.current
import org.kodein.arch.vie.timemachine.server.ui.inspector.whileShown
import kotlin.time.Instant
import kotlin.uuid.Uuid


internal interface NoticesVIE : VIE<NoticesVIE.Model, NoticesVIE.Intent, VIE.NoSignal> {

    /**
     * @property scope The selected scope, as the store still holds it: what the centre pane shows the timeline of.
     * @property rejections The rejected probes not dismissed, one per session however often it retried.
     * @property disconnected The banner for the selected scope's session, when it is disconnected.
     * @property screen What replaces the panes when there is nothing to browse.
     * @property release The newer release not dismissed.
     */
    data class Model(
        val scope: InspectorScope? = null,
        val rejections: List<RejectionNotice> = emptyList(),
        val disconnected: DisconnectedNotice? = null,
        val screen: Screen = Screen.None,
        val release: Release? = null,
    ) : VIE.Model

    sealed interface Screen {
        data object None : Screen

        /** No session yet, and the listener is on its way or listening. */
        data object Empty : Screen

        /** Nothing can connect: [failure] says what stopped the listener, and where it tried. */
        data class CannotListen(val failure: ListenerState.Failed) : Screen
    }

    sealed interface Intent : VIE.Intent {
        data class DismissRejection(val sessionId: Uuid) : Intent

        /** Listens again after a failure. */
        data object Retry : Intent

        /** Listens on another port, after a failure on this one. */
        data class SetPort(val port: Int) : Intent

        /** Listens for this computer only, after a failure of a listener open to the network. */
        data object ThisComputerOnly : Intent

        /** Hides the notice of the newer release. */
        data object DismissRelease : Intent
    }
}

internal data class RejectionNotice(
    val sessionId: Uuid,
    val name: String,
    val protocolVersion: Int,
    val attempts: Int,
    val lastAttemptAt: Instant,
)

internal data class DisconnectedNotice(val sessionId: Uuid, val name: String, val disconnectedAt: Instant?)

/**
 * What the window tells the developer apart from the panes: notices of what was turned away, of a newer
 * release, and of a session that is gone, and the screen when there is nothing to show; and [scope], which it resolved
 * to tell them, for the centre pane.
 */
private fun noticesModel(state: TimeMachineState, scope: InspectorScope?) = NoticesVIE.Model(
    scope = scope,
    rejections = state.rejections.values.filterNot { it.dismissed }
        .map { RejectionNotice(it.sessionId, it.name, it.protocolVersion, it.attempts, it.lastAttemptAt) },
    disconnected = scope?.let { state.sessions[it.sessionId] }?.takeIf { !it.isConnected }
        ?.let { DisconnectedNotice(it.id, it.session.name, it.disconnectedAt) },
    screen = when {
        state.listener is ListenerState.Failed -> NoticesVIE.Screen.CannotListen(state.listener)
        state.sessions.isEmpty() -> NoticesVIE.Screen.Empty
        else -> NoticesVIE.Screen.None
    },
    release = state.release,
)

/**
 * Its model says which screen the window shows, so it starts on the store's own: started on a
 * placeholder, the window would compose the panes of a store that has no session, and create their
 * ViewModels, before the empty screen replaced them.
 */
internal class NoticesVM(private val inspector: Inspector) :
    NoticesVIE, PaneViewModel<NoticesVIE.Model, NoticesVIE.Intent, VIE.NoSignal>(
        inspector.current().let { (state, selection) -> noticesModel(state, selection.scope) },
    ) {

    init {
        val inputs = combine(inspector.store.state, inspector.selection.state) { state, selection -> state to selection.resolvedIn(state).scope }
        project(inspector.whileShown(Key, inputs) { { (state, scope) -> noticesModel(state, scope) } }) { it }
    }

    override suspend fun process(intent: NoticesVIE.Intent) {
        when (intent) {
            is NoticesVIE.Intent.DismissRejection -> inspector.store.post(TimeMachineEvent.DismissRejection(intent.sessionId))
            NoticesVIE.Intent.Retry -> inspector.retry()
            is NoticesVIE.Intent.SetPort -> inspector.setPort(intent.port)
            NoticesVIE.Intent.ThisComputerOnly -> inspector.setReach(Reach.ThisComputer)
            NoticesVIE.Intent.DismissRelease -> inspector.store.post(TimeMachineEvent.DismissRelease)
        }
    }

    companion object {
        const val Key = "notices"
    }
}

internal fun Inspector.noticesPane() = Pane(NoticesVM.Key) { NoticesVM(this) }
