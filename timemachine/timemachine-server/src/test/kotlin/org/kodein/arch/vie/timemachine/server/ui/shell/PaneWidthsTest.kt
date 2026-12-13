package org.kodein.arch.vie.timemachine.server.ui.shell

import androidx.compose.ui.unit.dp
import org.kodein.arch.vie.timemachine.server.ui.inspector.InspectorViewState
import org.kodein.arch.vie.timemachine.server.ui.theme.InspectorDimens
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue


class PaneWidthsTest {

    // ---- What a movement starts from ---------------------------------------------------------------

    private val total = 1440.dp

    @Test
    fun `a splitter starts each movement from the width the last one gave, with no composition between`() {
        val viewState = InspectorViewState()
        val sessions = viewState.sessionsWidth
        repeat(4) { viewState.dragSessions(10.dp, total) }
        assertEquals(sessions + 40.dp, viewState.sessionsWidth)

        val right = viewState.rightWidth
        repeat(4) { viewState.dragRight(-10.dp, total) }
        assertEquals(right + 40.dp, viewState.rightWidth)

        val compact = viewState.compactRightWidth
        repeat(4) { viewState.dragCompactRight(-10.dp, total) }
        assertEquals(compact + 40.dp, viewState.compactRightWidth)
    }

    @Test
    fun `a splitter drags from the width shown, not from one that a narrow window clamped`() {
        val viewState = InspectorViewState()
        viewState.sessionsWidth = 600.dp
        // The right pane and the centre pane's 300 dp leave 380 dp.
        val narrow = 1100.dp
        val shown = viewState.shownSessionsWidth(narrow)
        assertTrue(shown < 600.dp, "the window leaves less than the width asked for: $shown")

        viewState.dragSessions((-10).dp, narrow)

        assertEquals(shown - 10.dp, viewState.sessionsWidth, "the first movement back moves the splitter")
    }

    @Test
    fun `a drag stops at the least and at what the others leave`() {
        val viewState = InspectorViewState()
        viewState.dragSessions((-1000).dp, total)
        assertEquals(InspectorDimens.minSessionsPane, viewState.sessionsWidth)

        viewState.dragSessions(1000.dp, total)
        assertEquals(total - viewState.shownRightWidth(total) - 300.dp, viewState.sessionsWidth, "the centre pane keeps its 300 dp")
    }
}
