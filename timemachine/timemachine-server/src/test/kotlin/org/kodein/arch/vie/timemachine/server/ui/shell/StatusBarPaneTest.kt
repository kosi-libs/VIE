package org.kodein.arch.vie.timemachine.server.ui.shell

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import org.kodein.arch.vie.test.runVMTest
import org.kodein.arch.vie.timemachine.server.core.TimeMachineEvent
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.model.Reach
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.ScenarioData
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.inspector
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.newInspector
import org.kodein.arch.vie.timemachine.server.ui.inspector.Inspector
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull


class StatusBarPaneTest {

    @Test
    fun `the status bar shows the address, the protocol and the connected sessions`() = runVMTest(
        newVM = {
            val inspector = inspector("main")
            inspector.visibility.show(StatusBarVM.Key)
            StatusBarVM(inspector)
        },
        block = {
            runCurrent()
            val model = model
            assertEquals(ListenerState.Listening(13229), model.listener)
            assertEquals("ws://localhost:13229/timemachine", model.address)
            assertEquals(1, model.connectedSessions)
        },
    )

    @Test
    fun `the status bar's first model is what the store holds, before the pane is shown`() = runVMTest(
        newVM = { StatusBarVM(inspector("main")) },
        block = {
            assertEquals(ListenerState.Listening(13229), model.listener)
            assertEquals("ws://localhost:13229/timemachine", model.address)
            assertEquals(1, model.connectedSessions)
        },
    )

    @Test
    fun `the status bar follows the addresses of a listener open to the network only, and passes the changes on`() {
        var collected = 0
        val addresses = MutableStateFlow(listOf("10.0.0.2"))
        val reaches = mutableListOf<Reach>()
        val ports = mutableListOf<Int>()
        lateinit var inspector: Inspector
        runVMTest(
            newVM = {
                inspector = ScenarioData.of("empty").newInspector(
                    backgroundScope, StandardTestDispatcher(testScheduler),
                    setReach = { reaches += it }, setPort = { ports += it },
                    addresses = flow { collected++; emitAll(addresses) },
                )
                inspector.visibility.show(StatusBarVM.Key)
                StatusBarVM(inspector)
            },
            block = {
                runCurrent()
                assertNull(model.addresses)
                assertEquals(0, collected)

                post(StatusBarVIE.Intent.SetReach(Reach.Network))
                post(StatusBarVIE.Intent.SetPort(4000))
                runCurrent()
                assertEquals(listOf(Reach.Network), reaches)
                assertEquals(listOf(4000), ports)

                inspector.store.post(TimeMachineEvent.ListenerChanged(ListenerState.Listening(4000, Reach.Network)))
                runCurrent()
                assertEquals(listOf("10.0.0.2"), model.addresses)
                assertEquals(4000, model.port)

                // The computer changes network while the listener stays as it is.
                addresses.value = listOf("192.168.0.7")
                runCurrent()
                assertEquals(listOf("192.168.0.7"), model.addresses)
                assertEquals(1, collected)

                inspector.store.post(TimeMachineEvent.ListenerChanged(ListenerState.Listening(4000)))
                runCurrent()
                assertNull(model.addresses)
            },
        )
    }

    @Test
    fun `a port the developer may not ask for is not passed on`() {
        val ports = mutableListOf<Int>()
        runVMTest(
            newVM = {
                val inspector = ScenarioData.of("empty").newInspector(
                    backgroundScope, StandardTestDispatcher(testScheduler), setPort = { ports += it },
                )
                inspector.visibility.show(StatusBarVM.Key)
                StatusBarVM(inspector)
            },
            block = {
                for (port in listOf(0, 80, 1023, 65536, 1024, 65535)) post(StatusBarVIE.Intent.SetPort(port))
                runCurrent()
                assertEquals(listOf(1024, 65535), ports)
            },
        )
    }

    @Test
    fun `a refusal is forgotten once dismissed`() {
        val refused = ListenerState.Refused(4000, Reach.ThisComputer, ListenerState.Failed.Reason.PortInUse, "Address already in use")
        lateinit var inspector: Inspector
        runVMTest(
            newVM = {
                inspector = ScenarioData.of("empty").newInspector(backgroundScope, StandardTestDispatcher(testScheduler))
                inspector.visibility.show(StatusBarVM.Key)
                StatusBarVM(inspector)
            },
            block = {
                inspector.store.post(TimeMachineEvent.ListenerChanged(ListenerState.Listening(13229, refused = refused)))
                runCurrent()
                assertEquals(ListenerState.Listening(13229, refused = refused), model.listener)

                post(StatusBarVIE.Intent.DismissRefusal)
                runCurrent()

                assertEquals(ListenerState.Listening(13229), model.listener)
            },
        )
    }
}
