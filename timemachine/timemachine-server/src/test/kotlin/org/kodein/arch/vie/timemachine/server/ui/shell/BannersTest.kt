@file:OptIn(ExperimentalTestApi::class)

package org.kodein.arch.vie.timemachine.server.ui.shell

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import org.kodein.arch.vie.timemachine.protocol.TimeMachineConnection
import org.kodein.arch.vie.timemachine.server.model.Release
import org.kodein.arch.vie.timemachine.server.ui.fixtures.contentTest
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.Demo


/** What the banners say, and what their action does. */
class BannersTest {

    private val session = Uuid.parse("00000000-0000-4000-8000-0000000000b1")

    @Test
    fun `a rejection banner names the probe turned away, and its action dismisses it`() {
        var dismissed = 0
        val notice = RejectionNotice(session, "Demo", protocolVersion = 1, attempts = 2, lastAttemptAt = Demo.now)
        contentTest(content = { RejectionBanner(notice) { dismissed++ } }) {
            assertEquals(1, onAllNodes(hasText("Rejected a connection from Demo", substring = true)).fetchSemanticsNodes().size)
            onNodeWithText("Dismiss").performClick()
            assertEquals(1, dismissed)
        }
    }

    /** A session name as long as a developer may give one, so that the actions are seen to keep their place. */
    private val longName = "Demo application on the integration tablet, staging backend"

    @Test
    fun `a rejection banner links a newer probe to the latest release, and an older one to the table of versions`() {
        val opened = mutableListOf<String>()
        val handler = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        fun click(protocolVersion: Int, label: String, advice: String) {
            val notice = RejectionNotice(session, longName, protocolVersion, attempts = 1, lastAttemptAt = Demo.now)
            contentTest(content = { CompositionLocalProvider(LocalUriHandler provides handler) { RejectionBanner(notice) {} } }) {
                assertEquals(1, onAllNodes(hasText(advice, substring = true)).fetchSemanticsNodes().size)
                onNodeWithText("Dismiss").assertIsDisplayed()
                onNodeWithText(label).assertIsDisplayed().performClick()
            }
        }

        click(TimeMachineConnection.protocolVersion + 1, LatestReleaseLabel, "Update this inspector.")
        click(TimeMachineConnection.protocolVersion - 1, CompatibleVersionsLabel, "Update the app's VIE dependency, or run an older inspector.")

        assertEquals(listOf(LatestReleaseUrl, VersionsUrl), opened)
    }

    @Test
    fun `a link that nothing can open shows its address`() {
        val handler = object : UriHandler {
            override fun openUri(uri: String): Unit = throw UnsupportedOperationException("No browser")
        }
        val notice = RejectionNotice(session, "Demo", TimeMachineConnection.protocolVersion + 1, attempts = 1, lastAttemptAt = Demo.now)
        contentTest(content = { CompositionLocalProvider(LocalUriHandler provides handler) { RejectionBanner(notice) {} } }) {
            assertEquals(0, onAllNodes(hasText(LatestReleaseUrl, substring = true)).fetchSemanticsNodes().size)

            onNodeWithText(LatestReleaseLabel).performClick()
            waitForIdle()

            onNode(hasText(LatestReleaseUrl, substring = true)).assertIsDisplayed()
        }
    }

    @Test
    fun `the notice of a release says its VIE version, links its page, and can be dismissed`() {
        val opened = mutableListOf<String>()
        val handler = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        var dismissed = 0
        val release = Release("0.4.0", "https://github.com/kosi-libs/VIE/releases/tag/v0.4.0")
        contentTest(content = { CompositionLocalProvider(LocalUriHandler provides handler) { ReleaseBanner(release) { dismissed++ } } }) {
            onNodeWithText("A newer inspector was released with VIE 0.4.0.", substring = true).assertIsDisplayed()

            onNodeWithText(ReleaseNotesLabel).performClick()
            onNodeWithText("Dismiss").performClick()

            assertEquals(listOf(release.notes), opened)
            assertEquals(1, dismissed)
        }
    }

    @Test
    fun `a disconnected banner names the session that went away`() {
        contentTest(content = { DisconnectedBanner(DisconnectedNotice(session, "Demo", disconnectedAt = null)) }) {
            assertTrue(onAllNodes(hasText("Demo disconnected.", substring = true)).fetchSemanticsNodes().isNotEmpty())
        }
    }
}
