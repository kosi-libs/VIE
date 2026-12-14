@file:OptIn(ExperimentalCoroutinesApi::class)

package org.kodein.arch.vie.timemachine.server.ui.rightpane.detail

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestResult
import org.kodein.arch.vie.VIE
import org.kodein.arch.vie.test.VMTestScope
import org.kodein.arch.vie.test.runVMTest
import org.kodein.arch.vie.timemachine.protocol.TimeMachineSequence
import org.kodein.arch.vie.timemachine.protocol.VIEObjectKind
import org.kodein.arch.vie.timemachine.server.core.TimeMachineEvent
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.Demo
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.ScenarioData
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.inspector
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.state
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.taskListScope
import org.kodein.arch.vie.timemachine.server.ui.inspector.Inspector
import org.kodein.arch.vie.timemachine.server.ui.inspector.ModelDiffs
import org.kodein.arch.vie.timemachine.server.ui.inspector.RightTab
import org.kodein.arch.vie.timemachine.server.ui.inspector.Selection
import org.kodein.arch.vie.timemachine.server.ui.json.DiffKind
import org.kodein.arch.vie.timemachine.server.ui.timeline.FollowState
import org.kodein.arch.vie.timemachine.server.ui.timeline.TimelineFilter
import org.kodein.arch.vie.timemachine.server.ui.timeline.TimelineProjector
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue


class DetailPaneTest {

    private fun detail(block: suspend VMTestScope<DetailVIE.Model, DetailVIE.Intent, VIE.NoSignal>.(Inspector) -> Unit): TestResult {
        lateinit var inspector: Inspector
        return runVMTest(
            newVM = {
                inspector = inspector("main")
                inspector.visibility.show(DetailVM.Key)
                DetailVM(inspector)
            },
            block = {
                runCurrent();
                block(inspector)
            },
        )
    }

    @Test
    fun `it shows the selected row, a Model's diff against the one before, and an intervention's number`() =
        detail { inspector ->
            assertNull(model.projection.row)

            inspector.selection.selectScope(taskListScope)
            inspector.selection.selectRow(TimeMachineSequence(208))
            runCurrent()
            assertEquals(TimeMachineSequence(208), model.projection.row?.sequence)
            assertEquals(Demo.taskList, model.projection.viewModelId)
            assertEquals(TimeMachineSequence(206), model.projection.diff?.previous)
            assertEquals(listOf(DiffKind.Added), model.projection.diff?.ops?.map { it.kind })

            inspector.selection.selectRow(TimeMachineSequence(238))
            runCurrent()
            assertEquals(3, model.projection.interventionNumber)
        }

    @Test
    fun `raw asks for the row's text, and a tree node toggles`() = detail { inspector ->
        inspector.selection.selectScope(taskListScope)
        inspector.selection.selectRow(TimeMachineSequence(208))
        runCurrent()
        assertNull(model.projection.rawText)

        post(DetailVIE.Intent.SetRaw(true))
        post(DetailVIE.Intent.ToggleNode(listOf("tasks")))
        runCurrent()
        assertTrue(model.projection.rawText!!.contains("\"tasks\""))
        assertEquals(setOf(emptyList(), listOf("tasks")), model.controls.jsonView.expanded)

        post(DetailVIE.Intent.ToggleNode(listOf("tasks")))
        runCurrent()
        assertEquals(setOf(emptyList()), model.controls.jsonView.expanded)
    }

    @Test
    fun `a store event that leaves the row alone does not write its text out again`() = detail { inspector ->
        inspector.selection.selectScope(taskListScope)
        inspector.selection.selectRow(TimeMachineSequence(208))
        post(DetailVIE.Intent.SetRaw(true))
        runCurrent()
        val text = model.projection.rawText
        assertNotNull(text)
        assertTrue(model.projection.canIntervene)

        inspector.store.post(TimeMachineEvent.Disconnected(Demo.connection, Demo.at(29_000)))
        runCurrent()

        assertFalse(model.projection.canIntervene, "the pane projected the new state")
        assertSame(text, model.projection.rawText, "the row's text is the one already written")
    }

    @Test
    fun `Edit and intervene opens the Composer on the selected row, and only when it can intervene`() =
        detail { inspector ->
            inspector.selection.selectScope(taskListScope)
            inspector.selection.selectRow(TimeMachineSequence(266))
            runCurrent()
            assertTrue(model.projection.canIntervene)

            post(DetailVIE.Intent.EditAndIntervene)
            runCurrent()

            val state = inspector.selection.state.value
            assertEquals(RightTab.Composer, state.tab)
            assertEquals(Demo.DeleteTask, state.composerRequest?.type)
            assertEquals(VIEObjectKind.Intent, state.composerRequest?.kind)
        }

    @Test
    fun `Show on an intervened row goes to the Composer tab`() = detail { inspector ->
        post(DetailVIE.Intent.ShowInterventions)
        runCurrent()
        assertEquals(RightTab.Composer, inspector.selection.state.value.tab)
    }

    @Test
    fun `a row the store evicted is none`() = detail { inspector ->
        inspector.selection.selectScope(taskListScope)
        inspector.selection.selectRow(TimeMachineSequence(200))
        runCurrent()
        assertNull(model.projection.row)
    }

    @Test
    fun `its first model is the row selected when it is created, before the pane is shown`() = runVMTest(
        newVM = {
            val inspector = inspector("main")
            inspector.selection.selectScope(taskListScope)
            inspector.selection.selectRow(TimeMachineSequence(208))
            DetailVM(inspector)
        },
        block = {
            assertEquals(TimeMachineSequence(208), model.projection.row?.sequence)
            assertEquals(TimeMachineSequence(206), model.projection.diff?.previous)
        },
    )

    @Test
    fun `the Detail tab shows the very diff the Timeline computed for its row`() {
        val state = ScenarioData.of("main").state()
        val diffs = ModelDiffs()
        val timeline = TimelineProjector(taskListScope, diffs).project(state, Selection(taskListScope), TimelineFilter(), FollowState.Following)
        val detail = detailProjection(state, Selection(taskListScope, row = TimeMachineSequence(208)), raw = false, diffs)

        assertSame(timeline.items.first { it.sequence == TimeMachineSequence(208) }.diff, assertNotNull(detail.diff))
    }
}
