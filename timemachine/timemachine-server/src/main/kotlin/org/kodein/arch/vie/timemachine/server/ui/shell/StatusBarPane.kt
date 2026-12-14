package org.kodein.arch.vie.timemachine.server.ui.shell

import org.kodein.arch.vie.VIE
import org.kodein.arch.vie.timemachine.protocol.TimeMachineConnection
import org.kodein.arch.vie.timemachine.server.core.TimeMachineState
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.ui.inspector.Inspector
import org.kodein.arch.vie.timemachine.server.ui.inspector.Pane
import org.kodein.arch.vie.timemachine.server.ui.inspector.PaneViewModel
import org.kodein.arch.vie.timemachine.server.ui.inspector.whileShown


internal interface StatusBarVIE : VIE<StatusBarVIE.Model, VIE.NoIntent, VIE.NoSignal> {

    /**
     * @property listener Where the listener stands.
     * @property address What probes connect to; `null` until it is listening.
     * @property connectedSessions How many of the [sessions] are connected.
     */
    data class Model(
        val listener: ListenerState = ListenerState.Starting,
        val address: String? = null,
        val protocolVersion: Int = TimeMachineConnection.protocolVersion,
        val connectedSessions: Int = 0,
        val sessions: Int = 0,
    ) : VIE.Model
}

/** What the status bar tells of [state]: where the listener stands, where probes connect, how many sessions are there. */
private fun statusBarModel(state: TimeMachineState) = StatusBarVIE.Model(
    listener = state.listener,
    address = (state.listener as? ListenerState.Listening)?.let { "ws://localhost:${it.port}${TimeMachineConnection.path}" },
    connectedSessions = state.sessions.values.count { it.isConnected },
    sessions = state.sessions.size,
)

internal class StatusBarVM(inspector: Inspector) :
    StatusBarVIE, PaneViewModel<StatusBarVIE.Model, VIE.NoIntent, VIE.NoSignal>(statusBarModel(inspector.store.state.value)) {

    init {
        project(inspector.whileShown(Key, inspector.store.state) { { state -> statusBarModel(state) } }) { it }
    }

    override suspend fun process(intent: VIE.NoIntent) = Unit

    companion object {
        const val Key = "status"
    }
}

internal fun Inspector.statusBarPane() = Pane(StatusBarVM.Key) { StatusBarVM(this) }
