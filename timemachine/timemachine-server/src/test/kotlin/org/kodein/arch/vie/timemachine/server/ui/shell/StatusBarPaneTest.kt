package org.kodein.arch.vie.timemachine.server.ui.shell

import org.kodein.arch.vie.test.runVMTest
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.inspector
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import kotlin.test.Test
import kotlin.test.assertEquals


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
}
