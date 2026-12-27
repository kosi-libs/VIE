@file:OptIn(ExperimentalTestApi::class)

package org.kodein.arch.vie.timemachine.server.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.model.Reach
import org.kodein.arch.vie.timemachine.server.ui.fixtures.contentTest
import org.kodein.arch.vie.timemachine.server.ui.fixtures.shown


/** The status bar and the empty screen on a model: what they say of the listener and of the sessions. */
class StatusBarContentTest {

    private val listening = StatusBarVIE.Model(
        listener = ListenerState.Listening(13229),
        address = "ws://localhost:13229/timemachine",
        connectedSessions = 1,
        sessions = 2,
    )

    private fun failed(reason: ListenerState.Failed.Reason, message: String) = StatusBarVIE.Model(listener = ListenerState.Failed(reason, message))

    /** The layout of the text of [this]: where its line ends, and what of it is read once it is cut. */
    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    @Test
    fun `the status bar says where it listens, and how many sessions are connected`() =
        contentTest(content = { StatusBarContent(listening, dark = false, onToggleTheme = {}) }) {
            assertTrue(shown("Listening on"))
            assertTrue(shown("ws://localhost:13229/timemachine"))
            assertTrue(shown("· protocol ${listening.protocolVersion}"))
            assertTrue(shown("1 of 2 sessions connected"))
            assertTrue(shown(LocalSecurityReminder))
        }

    @Test
    fun `the status bar of an inspector without a session has no key hints`() =
        contentTest(content = { StatusBarContent(listening.copy(connectedSessions = 0, sessions = 0), dark = false, onToggleTheme = {}) }) {
            assertTrue(shown("No sessions"))
            assertFalse(shown("↑↓ step · ⏎ expand · E edit & intervene · F follow"))
        }

    @Test
    fun `the status bar blames the port only when it is in use`() {
        contentTest(content = { StatusBarContent(failed(ListenerState.Failed.Reason.PortInUse, "Address already in use"), dark = false, onToggleTheme = {}) }) {
            assertTrue(shown("Not listening — port 13229 is in use"))
        }
        contentTest(content = { StatusBarContent(failed(ListenerState.Failed.Reason.Other, "Too many open files"), dark = false, onToggleTheme = {}) }) {
            assertTrue(shown("Not listening — port 13229 could not be opened"))
        }
    }

    @Test
    fun `the theme's glyph says what a click on it does, and does it`() {
        var toggled = 0
        // As wide as the full layout: narrower, the window is compact, and the bar leaves its key hints out.
        contentTest(width = 1440, content = { StatusBarContent(listening, dark = false, onToggleTheme = { toggled++ }) }) {
            onNodeWithContentDescription(DarkThemeDescription).performClick()

            assertEquals(1, toggled)
        }
    }

    @Test
    fun `the empty screen gives the address to connect to, once the listener has one`() {
        contentTest(content = { EmptyContent(StatusBarVIE.Model()) }) {
            assertTrue(shown("Waiting for an app to connect"))
            assertTrue(shown("Starting the listener…"))
        }
        contentTest(content = { EmptyContent(listening) }) {
            assertTrue(shown("ws://localhost:13229/timemachine"))
            assertFalse(shown("Starting the listener…"))
        }
    }

    @Test
    fun `the empty screen of a listener that starts shows the port and the reach it tries`() {
        contentTest(content = { EmptyContent(StatusBarVIE.Model(listener = ListenerState.Starting(4000))) }) {
            assertTrue(shown("Starting the listener…"))
            assertTrue(onAllNodesWithText("port = 4000", substring = true).fetchSemanticsNodes().isNotEmpty())
            assertTrue(shown("adb reverse tcp:4000 tcp:4000"))
        }
        contentTest(content = { EmptyContent(StatusBarVIE.Model(listener = ListenerState.Starting(4000, Reach.Network))) }) {
            assertTrue(shown(NetworkWarning))
            assertFalse(shown("adb reverse tcp:4000 tcp:4000"))
        }
    }

    @Test
    fun `the empty screen warns of what each reach leaves the listener open to`() {
        contentTest(content = { EmptyContent(listening) }) {
            assertTrue(shown(LocalWarning))
            assertFalse(shown(NetworkWarning))
        }
        contentTest(content = { EmptyContent(listening.copy(listener = ListenerState.Listening(13229, Reach.Network))) }) {
            assertTrue(shown(NetworkWarning))
            assertFalse(shown(LocalWarning))
        }
    }

    @Test
    fun `an open listener says that a running app takes a moment, and when the computer has no address`() {
        val open = listening.copy(listener = ListenerState.Listening(13229, Reach.Network))
        val moment = "An app that is already running may take up to 30 s to connect."
        val none = "No network address found on this computer."
        contentTest(content = { ReachHelp(open.copy(addresses = emptyList())) }) {
            assertTrue(shown(none))
            assertTrue(shown(moment))
        }
        contentTest(content = { ReachHelp(open.copy(addresses = listOf("10.0.0.2"))) }) {
            assertFalse(shown(none))
            assertTrue(shown(moment))
        }
        contentTest(content = { ReachHelp(listening) }) {
            assertFalse(shown(moment))
        }
    }

    @Test
    fun `the toggle opens the listener to the network and shows what another device is given`() {
        val intents = mutableListOf<StatusBarVIE.Intent>()
        var model by mutableStateOf(listening)
        contentTest(width = 1440, content = { StatusBarContent(model, dark = false, onToggleTheme = {}, onIntent = { intents += it }) }) {
            onNodeWithText(NetworkToggleLabel).performClick()
            waitForIdle()
            assertEquals<List<StatusBarVIE.Intent>>(listOf(StatusBarVIE.Intent.SetReach(Reach.Network)), intents)

            model = listening.copy(listener = ListenerState.Listening(13229, Reach.Network), addresses = listOf("10.0.0.2"))
            waitForIdle()

            assertTrue(shown(SecurityReminder))
            assertTrue(shown("host = \"10.0.0.2\""))

            // Escape closes the settings it opened, and the toggle is under the pointer again.
            onNodeWithContentDescription(PortFieldDescription).performClick()
            onNodeWithContentDescription(PortFieldDescription).performKeyInput { pressKey(Key.Escape) }
            waitForIdle()
            assertFalse(shown("host = \"10.0.0.2\""))

            onNodeWithText(NetworkToggleLabel).performClick()
            assertEquals(StatusBarVIE.Intent.SetReach(Reach.ThisComputer), intents.last())
        }
    }

    @Test
    fun `the connection settings give the adb command and ask for another port`() {
        val intents = mutableListOf<StatusBarVIE.Intent>()
        contentTest(width = 1440, content = { StatusBarContent(listening, dark = false, onToggleTheme = {}, onIntent = { intents += it }) }) {
            onNodeWithContentDescription(ConnectionSettingsDescription).performClick()
            waitForIdle()
            assertTrue(shown("adb reverse tcp:13229 tcp:13229"))

            onNodeWithContentDescription(PortFieldDescription).performTextReplacement("4000")
            waitForIdle()
            onNodeWithContentDescription(PortFieldDescription).performKeyInput { pressKey(Key.Enter) }

            assertEquals<List<StatusBarVIE.Intent>>(listOf(StatusBarVIE.Intent.SetPort(4000)), intents)
        }
    }

    @Test
    fun `the connection settings close the listener, the toggle being behind them`() {
        val intents = mutableListOf<StatusBarVIE.Intent>()
        val open = listening.copy(listener = ListenerState.Listening(13229, Reach.Network), addresses = listOf("10.0.0.2"))
        contentTest(width = 1440, content = { StatusBarContent(open, dark = false, onToggleTheme = {}, onIntent = { intents += it }) }) {
            onNodeWithContentDescription(ConnectionSettingsDescription).performClick()
            waitForIdle()

            onNodeWithText(CloseToTheNetwork).performClick()

            assertEquals<List<StatusBarVIE.Intent>>(listOf(StatusBarVIE.Intent.SetReach(Reach.ThisComputer)), intents)
        }
    }

    @Test
    fun `the connection settings open a listener on this computer to the network`() {
        val intents = mutableListOf<StatusBarVIE.Intent>()
        contentTest(content = { ConnectionPanel(listening, onIntent = { intents += it }) }) {
            onNodeWithText(OpenToTheNetwork).performClick()

            assertEquals<List<StatusBarVIE.Intent>>(listOf(StatusBarVIE.Intent.SetReach(Reach.Network)), intents)
        }
    }

    /**
     * What was refused is cut where the bar has not the room for it. Its first clause and the dash that ends
     * it are still read on screen, whatever the listener's reach, and so is the theme's glyph after it. The
     * bar is a busy one: each run of an app leaves a session, and their count takes room from the refusal.
     */
    @Test
    fun `what was refused keeps its first clause beside the toggle, at the narrowest full layout too, until dismissed`() {
        fun refused(port: Int, asked: Reach) = ListenerState.Refused(port, asked, ListenerState.Failed.Reason.PortInUse, "Address already in use")
        val cases = listOf(
            Triple(ListenerState.Listening(13229, Reach.ThisComputer, refused(13230, Reach.ThisComputer)), "Port 13230 is in use — still on 13229", "Port 13230 is in use"),
            Triple(ListenerState.Listening(13229, Reach.Network, refused(13230, Reach.Network)), "Port 13230 is in use — still on 13229", "Port 13230 is in use"),
            Triple(ListenerState.Listening(13229, Reach.ThisComputer, refused(13229, Reach.Network)), "Port 13229 is in use — still closed to the network", "Port 13229 is in use"),
            Triple(ListenerState.Listening(13229, Reach.Network, refused(13229, Reach.ThisComputer)), "Still open to the network — Port 13229 is in use", "Still open to the network"),
        )
        val busy = listening.copy(connectedSessions = 119, sessions = 120)
        val protocol = "· protocol ${listening.protocolVersion}"
        val intents = mutableListOf<StatusBarVIE.Intent>()
        // Every case is tried before any is reported: the first one cut does not hide the others.
        val cut = mutableListOf<String>()
        for ((listener, summary, clause) in cases) for (width in listOf(1200, 1280, 1440)) {
            assertTrue(summary.startsWith(clause), "\"$clause\" does not start \"$summary\"")
            intents.clear()
            contentTest(width = width, content = { StatusBarContent(busy.copy(listener = listener), dark = false, onToggleTheme = {}, onIntent = { intents += it }) }) {
                val read = onNodeWithText(summary).layout().getLineEnd(0, visibleEnd = true)
                if (read < clause.length + 2) cut += "At $width, ${listener.reach}: only \"${summary.take(read)}\" is read of \"$summary\""
                // The room comes from the protocol's version, left out while a refusal is shown.
                if (shown(protocol)) cut += "At $width, ${listener.reach}: the protocol's version is still shown"
                val theme = onNodeWithContentDescription(DarkThemeDescription).fetchSemanticsNode()
                assertTrue(theme.boundsInRoot.width > 0f, "At $width, the theme's glyph has no width")

                onNodeWithContentDescription(DismissRefusalDescription).performClick()

                assertEquals<List<StatusBarVIE.Intent>>(listOf(StatusBarVIE.Intent.DismissRefusal), intents)
            }
        }
        assertEquals(emptyList(), cut)
    }

    @Test
    fun `the connection settings say whole what the bar may cut`() {
        val summary = "Still open to the network — Port 13229 is in use"
        val refused = ListenerState.Refused(13229, Reach.ThisComputer, ListenerState.Failed.Reason.PortInUse, "Address already in use")
        val model = listening.copy(listener = ListenerState.Listening(13229, Reach.Network, refused), addresses = listOf("10.0.0.2"))
        contentTest(content = { ConnectionPanel(model, onIntent = {}) }) {
            // Not only held by the node, which holds a cut text whole: laid out to its last character, within its width.
            val layout = onNodeWithText(summary).layout()
            val last = layout.lineCount - 1
            assertEquals(summary.length, layout.getLineEnd(last, visibleEnd = true))
            assertTrue(layout.getLineRight(last) <= layout.size.width, "The settings cut \"$summary\"")
        }
    }

    @Test
    fun `what was refused of the toggle says what the listener still is`() {
        fun summary(asked: Reach, listening: Reach) = refusalSummary(
            ListenerState.Refused(13229, asked, ListenerState.Failed.Reason.PortInUse, "Address already in use"),
            ListenerState.Listening(13229, listening),
        )

        assertEquals("Port 13229 is in use — still closed to the network", summary(asked = Reach.Network, listening = Reach.ThisComputer))
        assertEquals("Still open to the network — Port 13229 is in use", summary(asked = Reach.ThisComputer, listening = Reach.Network))
    }

    @Test
    fun `a port other than the usual one is part of what an app is given`() {
        assertEquals("host = \"10.0.0.2\"", hostArguments("10.0.0.2", 13229))
        assertEquals("host = \"10.0.0.2\", port = 4000", hostArguments("10.0.0.2", 4000))
        contentTest(content = { EmptyContent(listening.copy(listener = ListenerState.Listening(4000))) }) {
            assertTrue(onAllNodesWithText("port = 4000", substring = true).fetchSemanticsNodes().isNotEmpty())
            assertTrue(shown("adb reverse tcp:4000 tcp:4000"))
        }
    }
}
