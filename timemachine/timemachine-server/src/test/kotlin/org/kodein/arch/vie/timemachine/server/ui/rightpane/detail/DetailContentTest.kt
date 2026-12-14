@file:OptIn(ExperimentalTestApi::class)

package org.kodein.arch.vie.timemachine.server.ui.rightpane.detail

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlin.test.Test
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.kodein.arch.vie.VIE.NoSignal
import org.kodein.arch.vie.test.MockVIE
import org.kodein.arch.vie.test.pendingIntents
import org.kodein.arch.vie.timemachine.protocol.TimeMachineSequence
import org.kodein.arch.vie.timemachine.protocol.VIEObjectKind
import org.kodein.arch.vie.timemachine.server.ui.fixtures.Rendered
import org.kodein.arch.vie.timemachine.server.ui.fixtures.contentTest
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.Demo
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.SampleWorld
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.ScenarioData
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.state
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.taskListScope
import org.kodein.arch.vie.timemachine.server.ui.fixtures.shown
import org.kodein.arch.vie.timemachine.server.ui.inspector.ModelDiff
import org.kodein.arch.vie.timemachine.server.ui.inspector.ModelDiffs
import org.kodein.arch.vie.timemachine.server.ui.inspector.Selection
import org.kodein.arch.vie.timemachine.server.ui.json.DiffKind
import org.kodein.arch.vie.timemachine.server.ui.json.DiffOp


/** The Detail tab's content on a model: what it shows of the selected row, and what its buttons post. */
class DetailContentTest {

    /** The Detail of row [sequence] of the main scenario's TaskListVM. */
    private fun detail(sequence: Long): MockVIE<DetailVIE.Model, DetailVIE.Intent, NoSignal> {
        val selection = Selection(scope = taskListScope, row = TimeMachineSequence(sequence))
        return MockVIE(DetailVIE.Model(projection = detailProjection(ScenarioData.of("main").state(), selection, raw = false, ModelDiffs())))
    }

    @Test
    fun `a row sent without its JSON because it was too large says so, and has nothing to intervene on`() {
        val b = Demo.Builder(Demo.connection)
        b.hello(Demo.session, Demo.at(0))
        b.started(Demo.taskListInfo, 0, Demo.at(10))
        b.observed(
            Demo.taskList, 1, Demo.at(20), VIEObjectKind.Model, Demo.TaskListModel, json = null,
            asString = "TaskListModel(tasks=[… (900 more characters)", truncated = true,
        )
        val selection = Selection(scope = taskListScope, row = TimeMachineSequence(1))
        val vie = MockVIE<DetailVIE.Model, DetailVIE.Intent, NoSignal>(
            DetailVIE.Model(projection = detailProjection(SampleWorld.state(b.events), selection, raw = false, ModelDiffs())),
        )
        assertFalse(vie.model.projection.canIntervene)
        contentTest(width = 420, height = 900, content = { vie.Rendered { DetailPaneContent(it) } }) {
            assertTrue(shown("TOSTRING"))
            assertTrue(shown(TooLargeNote))
            assertFalse(shown("FULL MODEL"))
        }
    }

    @Test
    fun `without a selected row, it says how to select one`() {
        val vie = MockVIE<DetailVIE.Model, DetailVIE.Intent, NoSignal>(DetailVIE.Model())
        contentTest(content = { vie.Rendered { DetailPaneContent(it) } }) {
            assertTrue(shown("No entry selected"))
        }
    }

    @Test
    fun `a Model's row shows what changed and the whole model, and its button asks to edit it`() {
        val vie = detail(208)
        val diff = assertNotNull(vie.model.projection.diff, "row #208 is a Model with one before it")
        assertTrue(vie.model.projection.canIntervene)
        contentTest(width = 420, height = 900, content = { vie.Rendered { DetailPaneContent(it) } }) {
            assertTrue(shown("CHANGES VS #${diff.previous}"))
            assertTrue(shown("TOSTRING"))
            assertTrue(shown("FULL MODEL"))

            onNodeWithText("Edit & intervene").performClick()

            assertEquals(listOf<DetailVIE.Intent>(DetailVIE.Intent.EditAndIntervene), vie.pendingIntents())
        }
    }

    /**
     * The Detail of row [sequence] of a TaskListVM whose Model rows, from #1, are [models]: a Model whose one
     * field `n` is that element, or, for `null`, one that came without its JSON.
     */
    private fun detailOf(sequence: Long, vararg models: Int?): MockVIE<DetailVIE.Model, DetailVIE.Intent, NoSignal> {
        val b = Demo.Builder(Demo.connection)
        b.hello(Demo.session, Demo.at(0))
        b.started(Demo.taskListInfo, 0, Demo.at(10))
        models.forEachIndexed { index, n ->
            b.observed(Demo.taskList, index + 1L, Demo.at(20L + index), VIEObjectKind.Model, Demo.TaskListModel, json = n?.let { buildJsonObject { put("n", JsonPrimitive(it)) } })
        }
        val selection = Selection(scope = taskListScope, row = TimeMachineSequence(sequence))
        return MockVIE(DetailVIE.Model(projection = detailProjection(SampleWorld.state(b.events), selection, raw = false, ModelDiffs())))
    }

    @Test
    fun `a Model equal to the one before it says that it has no differences`() {
        val vie = detailOf(2, 1, 1)
        contentTest(width = 420, height = 900, content = { vie.Rendered { DetailPaneContent(it) } }) {
            assertTrue(shown("CHANGES VS #1"))
            assertTrue(shown("No differences."))
        }
    }

    @Test
    fun `a Model that was not compared says which of the two came without its JSON, not that they do not differ`() {
        val withoutJson = detailOf(2, 1, null, 1)
        contentTest(width = 420, height = 900, content = { withoutJson.Rendered { DetailPaneContent(it) } }) {
            assertTrue(shown("CHANGES VS #1"))
            assertTrue(shown("Not compared — the app sent this Model without its JSON."))
            assertFalse(shown("No differences."))
        }
        val afterIt = detailOf(3, 1, null, 1)
        contentTest(width = 420, height = 900, content = { afterIt.Rendered { DetailPaneContent(it) } }) {
            assertTrue(shown("CHANGES VS #2"))
            assertTrue(shown("Not compared — the app sent #2 without its JSON."))
            assertFalse(shown("No differences."))
        }
    }

    /** Row #208's Detail, with a diff of [count] additions at `item0`, `item1`…: what the section lists says which it kept. */
    private fun detailWithChanges(count: Int): MockVIE<DetailVIE.Model, DetailVIE.Intent, NoSignal> {
        val projection = detail(208).model.projection
        val ops = List(count) { DiffOp(DiffKind.Added, listOf("item$it"), old = null, new = JsonPrimitive(it)) }
        return MockVIE(DetailVIE.Model(projection = projection.copy(diff = ModelDiff(projection.diff!!.previous, ops))))
    }

    @Test
    fun `a diff of a replaced list lists the first differences only, and counts the others`() {
        val vie = detailWithChanges(MaxDetailDiffOps + 50)
        contentTest(width = 420, height = 900, content = { vie.Rendered { DetailPaneContent(it) } }) {
            fun listed(path: String) = onAllNodes(hasText("+ $path ", substring = true)).fetchSemanticsNodes().isNotEmpty()
            assertTrue(listed("item${MaxDetailDiffOps - 1}"), "the last difference listed")
            assertFalse(listed("item$MaxDetailDiffOps"), "the first one left out")
            assertTrue(shown("… 50 more changes"))
        }
    }

    @Test
    fun `a diff that fits lists every difference, and counts none`() {
        val vie = detailWithChanges(3)
        contentTest(width = 420, height = 900, content = { vie.Rendered { DetailPaneContent(it) } }) {
            assertTrue(onAllNodes(hasText("+ item2 ", substring = true)).fetchSemanticsNodes().isNotEmpty())
            assertTrue(onAllNodes(hasText("more change", substring = true)).fetchSemanticsNodes().isEmpty())
        }
    }

    @Test
    fun `a row the inspector sent says so, and shows its interventions`() {
        val vie = detail(238)
        val number = assertNotNull(vie.model.projection.interventionNumber, "row #238 is the result of an intervention")
        contentTest(width = 420, height = 900, content = { vie.Rendered { DetailPaneContent(it) } }) {
            assertTrue(onNodeWithText("intervention #$number", substring = true).isDisplayed())

            onNodeWithText("Show").performClick()

            assertEquals(listOf<DetailVIE.Intent>(DetailVIE.Intent.ShowInterventions), vie.pendingIntents())
        }
    }
}
