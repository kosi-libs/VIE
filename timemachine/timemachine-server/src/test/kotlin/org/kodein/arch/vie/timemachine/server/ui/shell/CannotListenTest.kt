@file:OptIn(ExperimentalTestApi::class)

package org.kodein.arch.vie.timemachine.server.ui.shell

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.model.Reach
import org.kodein.arch.vie.timemachine.server.ui.fixtures.KeptClipboard
import org.kodein.arch.vie.timemachine.server.ui.fixtures.contentTest
import org.kodein.arch.vie.timemachine.server.ui.fixtures.shown
import org.kodein.arch.vie.timemachine.server.ui.theme.Glyph


/** What the screen says of a listener that did not start, by what stopped it. */
class CannotListenTest {

    private val closeTheOther = "Close the other inspector window."

    private val portInUse = ListenerState.Failed(ListenerState.Failed.Reason.PortInUse, "Address already in use")

    @Test
    fun `a port in use is what the screen tells how to free`() =
        contentTest(content = { CannotListenScreen(portInUse, onRetry = {}, onSetPort = {}, windows = false) }) {
            waitForIdle()

            assertTrue(shown(closeTheOther))
            assertTrue(shown("lsof -i :13229"))
            assertTrue(shown("Address already in use · localhost:13229"))
        }

    @Test
    fun `another failure shows what it says, and no way to free a port`() =
        contentTest(content = { CannotListenScreen(ListenerState.Failed(ListenerState.Failed.Reason.Other, "Too many open files"), onRetry = {}, onSetPort = {}, windows = false) }) {
            waitForIdle()

            assertTrue(shown("Too many open files"))
            assertTrue(shown("Retry"))
            assertFalse(shown(closeTheOther))
            assertFalse(shown("lsof -i :13229"))
        }

    @Test
    fun `the copy glyph copies the command, and is a check for a moment`() {
        val clipboard = KeptClipboard()
        contentTest(content = {
            CompositionLocalProvider(LocalClipboard provides clipboard) {
                CannotListenScreen(portInUse, onRetry = {}, onSetPort = {}, windows = false)
            }
        }) {
            waitForIdle()
            onNodeWithContentDescription(CopyCommandDescription).assertTextEquals(Glyph.ContentCopy.ligature)

            onNodeWithContentDescription(CopyCommandDescription).performClick()
            waitForIdle()

            assertEquals("lsof -i :13229", clipboard.text)
            onNodeWithContentDescription(CopyCommandDescription).assertTextEquals(Glyph.Check.ligature)

            mainClock.advanceTimeBy(2_000)
            onNodeWithContentDescription(CopyCommandDescription).assertTextEquals(Glyph.ContentCopy.ligature)
        }
    }

    @Test
    fun `on Windows the command is netstat's`() =
        contentTest(content = { CannotListenScreen(portInUse, onRetry = {}, onSetPort = {}, windows = true) }) {
            waitForIdle()

            assertTrue(shown("netstat -ano | findstr :13229"))
            assertFalse(shown("lsof -i :13229"))
        }

    @Test
    fun `the screen names the port and the addresses the listener tried`() {
        contentTest(content = { CannotListenScreen(portInUse.copy(port = 4000), onRetry = {}, onSetPort = {}, windows = false) }) {
            waitForIdle()

            assertTrue(shown("Address already in use · localhost:4000"))
        }
        contentTest(content = { CannotListenScreen(portInUse.copy(port = 4000, reach = Reach.Network), onRetry = {}, onSetPort = {}, windows = false) }) {
            waitForIdle()

            assertTrue(shown("lsof -i :4000"))
            assertTrue(shown("Address already in use · 0.0.0.0:4000"))
        }
    }

    @Test
    fun `a listener open to the network can be asked to listen on this computer only`() {
        var asked = 0
        contentTest(content = { CannotListenScreen(portInUse.copy(reach = Reach.Network), onRetry = {}, onSetPort = {}, onThisComputerOnly = { asked++ }, windows = false) }) {
            onNodeWithText(ListenOnThisComputerOnly).performClick()

            assertEquals(1, asked)
        }
        contentTest(content = { CannotListenScreen(portInUse, onRetry = {}, onSetPort = {}, windows = false) }) {
            assertFalse(shown(ListenOnThisComputerOnly))
        }
    }

    @Test
    fun `in a low window the screen scrolls down to the port`() =
        contentTest(height = 360, content = { CannotListenScreen(portInUse, onRetry = {}, onSetPort = {}, windows = false) }) {
            onNodeWithText(UseThisPort).performScrollTo().assertIsDisplayed()
        }

    @Test
    fun `another port can be asked for, once it is one`() {
        val asked = mutableListOf<Int>()
        contentTest(content = { CannotListenScreen(portInUse, onRetry = {}, onSetPort = { asked += it }, windows = false) }) {
            waitForIdle()
            onNodeWithText(UseThisPort).assertIsNotEnabled()

            onNodeWithContentDescription(PortFieldDescription).performTextReplacement("80")
            waitForIdle()
            onNodeWithText(UseThisPort).assertIsNotEnabled()
            assertTrue(shown("1024 – 65535"))

            onNodeWithContentDescription(PortFieldDescription).performTextReplacement("13230")
            waitForIdle()
            onNodeWithText(UseThisPort).performClick()

            assertEquals(listOf(13230), asked)
        }
    }

    @Test
    fun `a port with too many digits is refused, not cut to another one`() {
        val asked = mutableListOf<Int>()
        contentTest(content = { CannotListenScreen(portInUse, onRetry = {}, onSetPort = { asked += it }, windows = false) }) {
            onNodeWithContentDescription(PortFieldDescription).performTextReplacement("100000")
            waitForIdle()
            onNodeWithText(UseThisPort).assertIsNotEnabled()
            assertTrue(shown("1024 – 65535"))
            onNodeWithContentDescription(PortFieldDescription).performKeyInput { pressKey(Key.Enter) }
            assertEquals(emptyList(), asked)

            // Enter does reach the field: it asks for a port that is one.
            onNodeWithContentDescription(PortFieldDescription).performTextReplacement("13230")
            waitForIdle()
            onNodeWithContentDescription(PortFieldDescription).performKeyInput { pressKey(Key.Enter) }
            assertEquals(listOf(13230), asked)
        }
    }
}
