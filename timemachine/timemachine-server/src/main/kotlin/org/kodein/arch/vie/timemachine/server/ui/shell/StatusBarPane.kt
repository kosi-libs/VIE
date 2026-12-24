package org.kodein.arch.vie.timemachine.server.ui.shell

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.kodein.arch.vie.VIE
import org.kodein.arch.vie.timemachine.protocol.TimeMachineConnection
import org.kodein.arch.vie.timemachine.server.core.TimeMachineEvent
import org.kodein.arch.vie.timemachine.server.core.TimeMachineState
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.model.Reach
import org.kodein.arch.vie.timemachine.server.ui.inspector.Inspector
import org.kodein.arch.vie.timemachine.server.ui.inspector.Pane
import org.kodein.arch.vie.timemachine.server.ui.inspector.PaneViewModel
import org.kodein.arch.vie.timemachine.server.ui.inspector.whileShown


internal interface StatusBarVIE : VIE<StatusBarVIE.Model, StatusBarVIE.Intent, VIE.NoSignal> {

    /**
     * @property listener Where the listener stands.
     * @property address What probes on this computer connect to; `null` until it is listening.
     * @property connectedSessions How many of the [sessions] are connected.
     * @property addresses What another device may reach this computer at, while the listener is open to the
     *   network: `null` until they are read, and while it is not.
     */
    data class Model(
        val listener: ListenerState = ListenerState.Starting,
        val address: String? = null,
        val protocolVersion: Int = TimeMachineConnection.protocolVersion,
        val connectedSessions: Int = 0,
        val sessions: Int = 0,
        val addresses: List<String>? = null,
    ) : VIE.Model {

        /** The port listened on, or last tried; the usual one while the first attempt is on its way. */
        val port: Int
            get() = when (listener) {
                is ListenerState.Listening -> listener.port
                is ListenerState.Failed -> listener.port
                ListenerState.Starting -> TimeMachineConnection.port
            }

        /** Who can connect, or would have. */
        val reach: Reach
            get() = when (listener) {
                is ListenerState.Listening -> listener.reach
                is ListenerState.Failed -> listener.reach
                ListenerState.Starting -> Reach.ThisComputer
            }
    }

    sealed interface Intent : VIE.Intent {
        data class SetReach(val reach: Reach) : Intent
        data class SetPort(val port: Int) : Intent

        /** Forgets what [ListenerState.Listening.refused] says. */
        data object DismissRefusal : Intent
    }
}

/** What the status bar tells of [state]: where the listener stands, where probes connect, how many sessions are there. */
private fun statusBarModel(state: TimeMachineState, addresses: List<String>?) = StatusBarVIE.Model(
    listener = state.listener,
    address = (state.listener as? ListenerState.Listening)?.let { "ws://localhost:${it.port}${TimeMachineConnection.path}" },
    connectedSessions = state.sessions.values.count { it.isConnected },
    sessions = state.sessions.size,
    addresses = addresses,
)

@OptIn(ExperimentalCoroutinesApi::class)
internal class StatusBarVM(private val inspector: Inspector) :
    StatusBarVIE, PaneViewModel<StatusBarVIE.Model, StatusBarVIE.Intent, VIE.NoSignal>(
        statusBarModel(inspector.store.state.value, addresses = null),
    ) {

    init {
        val state = inspector.store.state
        // The computer's addresses are only asked for while another device can use them.
        val addresses = state.map { (it.listener as? ListenerState.Listening)?.reach == Reach.Network }
            .distinctUntilChanged()
            .flatMapLatest { open -> if (open) inspector.addresses else flowOf(null) }
        val inputs = combine(state, addresses) { current, known -> current to known }
        project(inspector.whileShown(Key, inputs) { { (current, known) -> statusBarModel(current, known) } }) { it }
    }

    override suspend fun process(intent: StatusBarVIE.Intent) {
        when (intent) {
            is StatusBarVIE.Intent.SetReach -> inspector.setReach(intent.reach)
            is StatusBarVIE.Intent.SetPort -> inspector.setPort(intent.port)
            StatusBarVIE.Intent.DismissRefusal -> inspector.store.post(TimeMachineEvent.DismissRefusal)
        }
    }

    companion object {
        const val Key = "status"
    }
}

internal fun Inspector.statusBarPane() = Pane(StatusBarVM.Key) { StatusBarVM(this) }
