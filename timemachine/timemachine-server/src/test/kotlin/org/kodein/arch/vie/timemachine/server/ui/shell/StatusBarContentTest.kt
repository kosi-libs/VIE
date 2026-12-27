@file:OptIn(ExperimentalTestApi::class)

package org.kodein.arch.vie.timemachine.server.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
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
        address = "ws://localhost:13229/vie-timemachine",
        connectedSessions = 1,
        sessions = 2,
    )

    private fun failed(reason: ListenerState.Failed.Reason, message: String) = StatusBarVIE.Model(listener = ListenerState.Failed(reason, message))

    @Test
    fun `the status bar says where it listens, and how many sessions are connected`() =
        contentTest(content = { StatusBarContent(listening, dark = false, onToggleTheme = {}) }) {
            assertTrue(shown("Listening on"))
            assertTrue(shown("ws://localhost:13229/vie-timemachine"))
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
            assertTrue(shown("ws://localhost:13229/vie-timemachine"))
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

    /** What was refused, and the theme's glyph after it, are read on screen, not only by accessibility. */
    @Test
    fun `what was refused is said beside the toggle, at the narrowest full layout too, until dismissed`() {
        val refused = ListenerState.Refused(13230, Reach.ThisComputer, ListenerState.Failed.Reason.PortInUse, "Address already in use")
        val model = listening.copy(listener = ListenerState.Listening(13229, refused = refused), sessions = 2)
        val intents = mutableListOf<StatusBarVIE.Intent>()
        for (width in listOf(1200, 1280, 1440)) {
            intents.clear()
            contentTest(width = width, content = { StatusBarContent(model, dark = false, onToggleTheme = {}, onIntent = { intents += it }) }) {
                val summary = onNodeWithText("Port 13230 is in use — still on 13229").fetchSemanticsNode()
                assertTrue(summary.boundsInRoot.width > 150f, "At $width, the refusal is ${summary.boundsInRoot.width} px wide")
                val theme = onNodeWithContentDescription(DarkThemeDescription).fetchSemanticsNode()
                assertTrue(theme.boundsInRoot.width > 0f, "At $width, the theme's glyph has no width")

                onNodeWithContentDescription(DismissRefusalDescription).performClick()

                assertEquals<List<StatusBarVIE.Intent>>(listOf(StatusBarVIE.Intent.DismissRefusal), intents)
            }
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
