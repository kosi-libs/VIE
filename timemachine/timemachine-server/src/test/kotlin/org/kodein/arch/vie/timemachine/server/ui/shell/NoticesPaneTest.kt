@file:OptIn(ExperimentalCoroutinesApi::class)

package org.kodein.arch.vie.timemachine.server.ui.shell

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import org.kodein.arch.vie.test.runVMTest
import org.kodein.arch.vie.timemachine.server.model.Release
import org.kodein.arch.vie.timemachine.server.core.TimeMachineEvent
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.model.Reach
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.Demo
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.FixedClock
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.ScenarioData
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.inspector
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.newInspector
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.taskListScope
import org.kodein.arch.vie.timemachine.server.ui.inspector.Inspector
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue


class NoticesPaneTest {

    @Test
    fun `the cannot-listen screen, and a retry, a port and a way back to this computer that go to the bundle`() {
        var retried = 0
        val reaches = mutableListOf<Reach>()
        val ports = mutableListOf<Int>()
        lateinit var inspector: Inspector
        runVMTest(
            newVM = {
                inspector = ScenarioData.of("cannotListen").newInspector(
                    backgroundScope, StandardTestDispatcher(testScheduler), FixedClock(Demo.now),
                    retry = { retried++ }, setReach = { reaches += it }, setPort = { ports += it },
                )
                inspector.visibility.show(NoticesVM.Key)
                NoticesVM(inspector)
            },
            block = {
                runCurrent()
                assertEquals(NoticesVIE.Screen.CannotListen(ListenerState.Failed(ListenerState.Failed.Reason.PortInUse, "Address already in use")), model.screen)
                post(NoticesVIE.Intent.Retry)
                post(NoticesVIE.Intent.SetPort(4000))
                post(NoticesVIE.Intent.ThisComputerOnly)
                runCurrent()
                assertEquals(1, retried)
                assertEquals(listOf(4000), ports)
                assertEquals(listOf(Reach.ThisComputer), reaches)
            },
        )
    }

    @Test
    fun `no session yet is the empty screen`() = runVMTest(
        newVM = {
            val inspector = inspector("empty")
            inspector.visibility.show(NoticesVM.Key)
            NoticesVM(inspector)
        },
        block = {
            runCurrent()
            assertEquals(NoticesVIE.Screen.Empty, model.screen)
        },
    )

    @Test
    fun `a rejected probe is one notice however often it retried, until it is dismissed`() {
        lateinit var inspector: Inspector
        runVMTest(
            newVM = {
                inspector = inspector("rejected")
                inspector.visibility.show(NoticesVM.Key)
                NoticesVM(inspector)
            },
            block = {
                runCurrent()
                val notice = model.rejections.single()
                assertEquals(2, notice.attempts)
                assertEquals("Demo", notice.name)

                post(NoticesVIE.Intent.DismissRejection(notice.sessionId))
                runCurrent()
                assertTrue(model.rejections.isEmpty())
            },
        )
    }

    @Test
    fun `a newer release is a notice until it is dismissed`() {
        val release = Release("0.4.0", "https://github.com/kosi-libs/VIE/releases/tag/v0.4.0")
        lateinit var inspector: Inspector
        runVMTest(
            newVM = {
                inspector = inspector("main")
                inspector.visibility.show(NoticesVM.Key)
                NoticesVM(inspector)
            },
            block = {
                runCurrent()
                assertNull(model.release)

                inspector.store.post(TimeMachineEvent.ReleaseFound(release))
                runCurrent()
                assertEquals(release, model.release)

                post(NoticesVIE.Intent.DismissRelease)
                runCurrent()
                assertNull(model.release)
            },
        )
    }

    @Test
    fun `the selected scope's disconnected session has a banner`() = runVMTest(
        newVM = {
            val inspector = inspector("disconnected")
            inspector.visibility.show(NoticesVM.Key)
            inspector.selection.selectScope(taskListScope)
            NoticesVM(inspector)
        },
        block = {
            runCurrent()
            assertEquals("Demo", model.disconnected?.name)
            assertEquals(NoticesVIE.Screen.None, model.screen)
        },
    )

    @Test
    fun `the scope is the selected one, for as long as the store holds it`() {
        lateinit var inspector: Inspector
        runVMTest(
            newVM = {
                inspector = inspector("disconnected")
                inspector.visibility.show(NoticesVM.Key)
                NoticesVM(inspector)
            },
            block = {
                runCurrent()
                assertNull(model.scope)

                inspector.selection.selectScope(taskListScope)
                runCurrent()
                assertEquals(taskListScope, model.scope)

                inspector.store.post(TimeMachineEvent.ClearSession(Demo.session.id))
                runCurrent()
                assertNull(model.scope)
            },
        )
    }

    @Test
    fun `the notices' first model is what the store holds, before the pane is shown`() {
        runVMTest(newVM = { NoticesVM(inspector("empty")) }) {
            assertEquals(NoticesVIE.Screen.Empty, model.screen)
        }
        runVMTest(newVM = { NoticesVM(inspector("cannotListen")) }) {
            assertEquals(NoticesVIE.Screen.CannotListen(ListenerState.Failed(ListenerState.Failed.Reason.PortInUse, "Address already in use")), model.screen)
        }
        runVMTest(newVM = { NoticesVM(inspector("disconnected").also { it.selection.selectScope(taskListScope) }) }) {
            assertEquals("Demo", model.disconnected?.name)
            assertEquals(taskListScope, model.scope)
        }
    }

    @Test
    fun `a port asked from the cannot-listen screen is passed on only when the developer may ask for it`() {
        val ports = mutableListOf<Int>()
        runVMTest(
            newVM = {
                val inspector = ScenarioData.of("cannotListen").newInspector(
                    backgroundScope, StandardTestDispatcher(testScheduler), setPort = { ports += it },
                )
                inspector.visibility.show(NoticesVM.Key)
                NoticesVM(inspector)
            },
            block = {
                for (port in listOf(0, 80, 1023, 65536, 1024, 65535)) post(NoticesVIE.Intent.SetPort(port))
                runCurrent()
                assertEquals(listOf(1024, 65535), ports)
            },
        )
    }
}
