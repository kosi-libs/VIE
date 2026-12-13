@file:OptIn(ExperimentalCoroutinesApi::class)

package org.kodein.arch.vie.timemachine.server.ui.sessions

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestResult
import org.kodein.arch.vie.VIE
import org.kodein.arch.vie.test.VMTestScope
import org.kodein.arch.vie.test.runVMTest
import org.kodein.arch.vie.timemachine.protocol.VIEObjectKind
import org.kodein.arch.vie.timemachine.server.core.TimeMachineEvent
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.Demo
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.ScenarioData
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.demoSession
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.inspector
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.taskListScope
import org.kodein.arch.vie.timemachine.server.ui.inspector.Inspector
import org.kodein.arch.vie.timemachine.server.ui.inspector.InspectorScope
import org.kodein.arch.vie.timemachine.server.ui.inspector.ViewModelStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant


class SessionsPaneTest {

    private fun sessions(
        scenario: String = "main",
        data: ScenarioData = ScenarioData.of(scenario),
        block: suspend VMTestScope<SessionsVIE.Model, SessionsVIE.Intent, VIE.NoSignal>.(Inspector) -> Unit,
    ): TestResult {
        lateinit var inspector: Inspector
        return runVMTest(
            newVM = {
                inspector = inspector(data.id, data)
                inspector.visibility.show("sessions")
                SessionsVM(inspector)
            },
            block = {
                runCurrent()
                block(inspector)
            },
        )
    }

    @Test
    fun `it lists the sessions with their ViewModels, their activity and what clearing does`() = sessions {
        val live = model.sessions.first { it.connected }
        val gone = model.sessions.first { !it.connected }
        assertEquals(listOf("Demo", "Demo"), model.sessions.map { it.name })
        assertEquals(4, live.viewModels.size)
        assertEquals("Clear 1 closed ViewModel", live.clearLabel)
        assertTrue(live.clearEnabled)
        assertEquals("Clear session", gone.clearLabel)
        assertTrue(live.viewModels.all { it.sparkline.size == 10 })
        assertEquals(1, model.disconnectedSessions)
        val closed = live.viewModels.first { it.id == Demo.editTaskClosed }
        assertEquals(ViewModelStatus.Closed, closed.status)
        assertTrue(closed.startSeen)
        assertEquals(false, live.viewModels.first { it.id == Demo.taskList }.startSeen, "first seen, not started")
        assertEquals(ViewModelStatus.SessionDisconnected, gone.viewModels.single { it.id == Demo.oldTaskList }.status)
    }

    @Test
    fun `a connected session with nothing closed has its clear action greyed`() = sessions("main") { inspector ->
        inspector.store.post(TimeMachineEvent.ClearSession(Demo.session.id))
        runCurrent()
        val live = model.sessions.first { it.connected }
        assertEquals("Clear closed ViewModels", live.clearLabel)
        assertTrue(!live.clearEnabled)
    }

    @Test
    fun `selecting a scope writes the holder and shows as selected`() = sessions { inspector ->
        post(SessionsVIE.Intent.SelectScope(taskListScope))
        runCurrent()

        assertEquals(taskListScope, inspector.selection.state.value.scope)
        assertEquals(taskListScope, model.selected)

        // The store drops the session: the holder keeps its value, the pane reads none.
        inspector.store.post(TimeMachineEvent.Disconnected(Demo.connection, Demo.now))
        inspector.store.post(TimeMachineEvent.ClearSession(Demo.session.id))
        runCurrent()
        assertEquals(null, model.selected)
        assertEquals(taskListScope, inspector.selection.state.value.scope)
    }

    // Folding: the developer's, kept in the pane's controls.

    private val settingsScope = InspectorScope.ViewModel(Demo.session.id, Demo.settings)

    @Test
    fun `a session is unfolded until its chevron folds it, and unfolds again`() = sessions {
        assertEquals(emptySet(), model.controls.collapsed)

        post(SessionsVIE.Intent.ToggleSession(Demo.session.id))
        runCurrent()
        assertEquals(setOf(Demo.session.id), model.controls.collapsed)

        post(SessionsVIE.Intent.ToggleSession(Demo.session.id))
        runCurrent()
        assertEquals(emptySet(), model.controls.collapsed)
    }

    @Test
    fun `folding the session of the selected ViewModel leaves the selection where it is`() = sessions { inspector ->
        post(SessionsVIE.Intent.SelectScope(taskListScope))
        runCurrent()

        post(SessionsVIE.Intent.ToggleSession(Demo.session.id))
        runCurrent()

        assertEquals(setOf(Demo.session.id), model.controls.collapsed)
        assertEquals(taskListScope, inspector.selection.state.value.scope)
        assertEquals(taskListScope, model.selected)
    }

    @Test
    fun `a selection that moves to a ViewModel of a folded session unfolds it, and one that moves to the session does not`() = sessions { inspector ->
        post(SessionsVIE.Intent.SelectScope(taskListScope))
        runCurrent()
        post(SessionsVIE.Intent.ToggleSession(Demo.session.id))
        runCurrent()
        assertEquals(setOf(Demo.session.id), model.controls.collapsed)

        // The session's own row, which is still there when folded.
        inspector.selection.selectScope(demoSession)
        runCurrent()
        assertEquals(setOf(Demo.session.id), model.controls.collapsed)

        // From elsewhere than the pane: the chip of a row in the session's timeline.
        inspector.selection.selectScope(settingsScope)
        runCurrent()
        assertEquals(emptySet(), model.controls.collapsed)
    }

    @Test
    fun `a session the store drops is not kept as folded, and the others are`() = sessions { inspector ->
        post(SessionsVIE.Intent.ToggleSession(Demo.session.id))
        post(SessionsVIE.Intent.ToggleSession(Demo.oldSession.id))
        runCurrent()
        assertEquals(setOf(Demo.session.id, Demo.oldSession.id), model.controls.collapsed)

        inspector.store.post(TimeMachineEvent.ClearDisconnected)
        runCurrent()

        assertEquals(setOf(Demo.session.id), model.controls.collapsed)
    }

    @Test
    fun `clearing posts to the store`() = sessions { inspector ->
        post(SessionsVIE.Intent.ClearDisconnected)
        runCurrent()
        assertEquals(1, inspector.store.state.value.sessions.size)
        assertEquals(1, model.sessions.size)

        post(SessionsVIE.Intent.ClearSession(Demo.session.id))
        runCurrent()
        // A connected session only loses its closed ViewModels.
        assertEquals(3, model.sessions.single().viewModels.size)
    }

    // The sparkline: a window ending at now, re-read at each 3 s bucket boundary.

    /** A clock 1 s into a bucket, and one row 0.5 s before it, so the next boundary is 2 s away. */
    private val tickNow: Instant = Instant.fromEpochMilliseconds(3_000L * 600_000 + 1_000)

    private val tickData = ScenarioData(
        id = "tick",
        now = tickNow,
        events = Demo.Builder(Demo.connection).apply {
            hello(Demo.session, tickNow - 5_000.milliseconds)
            observed(
                Demo.taskList,
                0,
                tickNow - 500.milliseconds,
                VIEObjectKind.Model,
                Demo.TaskListModel,
                Demo.taskListModel(null)
            )
        }.events,
    )

    private val VMTestScope<SessionsVIE.Model, SessionsVIE.Intent, VIE.NoSignal>.sparkline
        get() = model.sessions.single().viewModels.single { it.id == Demo.taskList }.sparkline

    @Test
    fun `a shown Sessions pane's sparkline shifts at a bucket boundary and not between two`() =
        sessions(data = tickData) {
            assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 1), sparkline)

            advanceTimeBy(1_900.milliseconds)
            runCurrent()
            assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 1), sparkline, "1.9 s on: still the same bucket")

            advanceTimeBy(200.milliseconds)
            runCurrent()
            assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 0, 1, 0), sparkline, "past the boundary: every bar shifted")

            advanceTimeBy(3_000.milliseconds)
            runCurrent()
            assertEquals(listOf(0, 0, 0, 0, 0, 0, 0, 1, 0, 0), sparkline)
        }

    @Test
    fun `a hidden Sessions pane does not tick`() = sessions(data = tickData) { inspector ->
        inspector.visibility.hide("sessions")
        runCurrent()
        val before = model

        advanceTimeBy(10_000.milliseconds)
        runCurrent()
        assertEquals(before, model)

        inspector.visibility.show("sessions")
        runCurrent()
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 1, 0, 0, 0), sparkline, "caught up to the clock")
    }

    @Test
    fun `selecting the session scope is a scope too`() = sessions { inspector ->
        post(SessionsVIE.Intent.SelectScope(demoSession))
        runCurrent()
        assertEquals(demoSession, model.selected)
        assertEquals(null, inspector.selection.state.value.row)
    }

    @Test
    fun `its first model is what the store holds, before the pane is shown`() = runVMTest(
        newVM = { SessionsVM(inspector("main").also { it.selection.selectScope(taskListScope) }) },
        block = {
            assertEquals(2, model.sessions.size)
            assertTrue(model.sessions.first { it.connected }.viewModels.all { it.sparkline.size == 10 })
            assertEquals(taskListScope, model.selected)
        },
    )
}
