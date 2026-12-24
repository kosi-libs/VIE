@file:OptIn(ExperimentalTestApi::class)

package org.kodein.arch.vie.timemachine.server.ui.shell

import org.kodein.arch.vie.timemachine.protocol.TimeMachineConnection
import org.kodein.arch.vie.timemachine.server.model.Reach
import org.kodein.arch.vie.timemachine.server.model.Release
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.ScenarioAddress
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.kodein.arch.vie.timemachine.protocol.TimeMachineSequence
import org.kodein.arch.vie.timemachine.server.core.TimeMachineEvent
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.ui.fixtures.inspectorTest
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.Demo
import org.kodein.arch.vie.timemachine.server.ui.fixtures.scenario.ScenarioData
import org.kodein.arch.vie.timemachine.server.ui.fixtures.until
import org.kodein.arch.vie.timemachine.server.ui.inspector.InspectorScope
import org.kodein.arch.vie.timemachine.server.ui.inspector.InspectorSelection
import org.kodein.arch.vie.timemachine.server.ui.inspector.InspectorViewState
import org.kodein.arch.vie.timemachine.server.ui.inspector.RightTab
import org.kodein.arch.vie.timemachine.server.ui.rightpane.currentmodel.HideRightPaneDescription
import org.kodein.arch.vie.timemachine.server.ui.sessions.CollapseSessionDescription
import org.kodein.arch.vie.timemachine.server.ui.sessions.ExpandSessionDescription
import org.kodein.arch.vie.timemachine.server.ui.sessions.RailMenuDescription


/**
 * One screen of the window: the real [InspectorWindow] over a scenario, as wide and high as the scene,
 * with what the developer set and selected.
 *
 * @property name The name of its renders: `<name>-<theme>.png`.
 * @property view What the developer set in the window.
 * @property select What the developer selected.
 * @property act What the developer did in the window once it was composed, when the screen takes it.
 * @property landmarks What only this screen shows once the store's events and the panes' projections are
 *   all in: what the test asserts, and what a render waits for.
 */
internal class ShellScene(
    val name: String,
    val data: ScenarioData,
    val width: Int = 1440,
    val height: Int = 900,
    val view: InspectorViewState.() -> Unit = {},
    val select: InspectorSelection.() -> Unit = {},
    val act: suspend DesktopComposeUiTest.() -> Unit = {},
    val landmarks: List<SemanticsMatcher>,
)

private val taskList = InspectorScope.ViewModel(Demo.session.id, Demo.taskList)

/** A listener that failed for another reason than its port: the catalogue's scenario is a port in use. */
private val notAPortInUse = TimeMachineEvent.ListenerChanged(ListenerState.Failed(ListenerState.Failed.Reason.Other, "Too many open files"))

/** A listener the developer opened to the network. */
private val openToTheNetwork = TimeMachineEvent.ListenerChanged(ListenerState.Listening(TimeMachineConnection.port, Reach.Network))

/** A listener that stayed where it was, the port asked of it being taken. */
private val refusedPort = TimeMachineEvent.ListenerChanged(
    ListenerState.Listening(
        TimeMachineConnection.port,
        refused = ListenerState.Refused(13230, Reach.ThisComputer, ListenerState.Failed.Reason.PortInUse, "Address already in use"),
    ),
)

/** A newer inspector than the one running. */
private val aRelease = TimeMachineEvent.ReleaseFound(Release("0.4.0", "https://github.com/kosi-libs/VIE/releases/tag/v0.4.0"))

/** Row #208 of TaskListVM, a Model. */
private val aModel: InspectorSelection.() -> Unit = { selectScope(taskList); selectRow(TimeMachineSequence(208)) }

/** Row #238 of TaskListVM, the result of intervention #3. */
private val intervened: InspectorSelection.() -> Unit = { selectScope(taskList); selectRow(TimeMachineSequence(238)) }

private fun text(text: String) = hasText(text)
private fun textWith(part: String) = hasText(part, substring = true)

/** The screens with nothing to browse. */
internal val ShellScreens = listOf(
    ShellScene("empty", ScenarioData.of("empty"), landmarks = listOf(text("Waiting for an app to connect"), text("No sessions"))),
    ShellScene(
        "cannot-listen", ScenarioData.of("cannotListen"),
        landmarks = listOf(
            text("Close the other inspector window."), text(portHolderCommand(TimeMachineConnection.port, onWindows)),
            text("Not listening — port 13229 is in use"),
        ),
    ),
    ShellScene(
        "cannot-listen-other", ScenarioData("cannotListen", listOf(notAPortInUse)),
        landmarks = listOf(text("Too many open files"), text("Retry"), text("Not listening — port 13229 could not be opened")),
    ),
    ShellScene(
        "network", ScenarioData("empty", listOf(openToTheNetwork)),
        landmarks = listOf(text(NetworkWarning), text("host = \"$ScenarioAddress\""), text(SecurityReminder)),
    ),
)

/** The full layout on a selected ViewModel, on each tab of the right pane. */
internal val ShellViewModelScenes = listOf(
    ShellScene(
        "detail", ScenarioData.of("main"), select = aModel,
        landmarks = listOf(text("Clear disconnected"), text("TaskListVM"), text("Current model"), textWith("#208 · "), text("FULL MODEL")),
    ),
    ShellScene(
        "composer", ScenarioData.of("main"), select = { aModel(); selectTab(RightTab.Composer) },
        landmarks = listOf(text("Clear disconnected"), text("TaskListVM"), text("Current model"), text("Replace model"), text("RECENT INTERVENTIONS")),
    ),
    // The connected session, the second of the two, folded from its chevron: its selected ViewModel is out of sight.
    ShellScene(
        "folded", ScenarioData.of("main"), select = aModel,
        act = {
            until { onAllNodes(hasContentDescription(CollapseSessionDescription)).fetchSemanticsNodes().size == 2 }
            onAllNodes(hasContentDescription(CollapseSessionDescription))[1].performClick()
        },
        landmarks = listOf(hasContentDescription(ExpandSessionDescription), textWith("· 4 ViewModels"), text("Clear session"), textWith("#208 · ")),
    ),
    // Open to the network, with the connection settings over the panes.
    ShellScene(
        "connection", ScenarioData("main", ScenarioData.of("main").events + openToTheNetwork), select = aModel,
        act = {
            until { onAllNodes(hasContentDescription(ConnectionSettingsDescription)).fetchSemanticsNodes().isNotEmpty() }
            onNode(hasContentDescription(ConnectionSettingsDescription)).performClick()
        },
        landmarks = listOf(text("Connection"), text("host = \"$ScenarioAddress\""), hasContentDescription(PortFieldDescription)),
    ),
)

/** The notice of a newer release over the full layout, at its usual width and at a narrower one. */
internal val ShellReleaseScenes = listOf("release" to DpSize(1440.dp, 900.dp), "release-narrow" to DpSize(1200.dp, 800.dp)).map { (name, size) ->
    ShellScene(
        name, ScenarioData("main", ScenarioData.of("main").events + aRelease),
        width = size.width.value.toInt(), height = size.height.value.toInt(), select = aModel,
        landmarks = listOf(textWith("released with VIE 0.4.0"), text(ReleaseNotesLabel), text("TaskListVM")),
    )
}

/** The compact layout: its rail, its drawer, its folded right pane, and its empty screen. */
internal val ShellCompactScenes = listOf(
    ShellScene(
        "compact", ScenarioData.of("main"), width = 1000, height = 700, select = intervened,
        landmarks = listOf(hasContentDescription(RailMenuDescription), text("TaskListVM"), hasContentDescription(HideRightPaneDescription), textWith("intervention #3")),
    ),
    ShellScene(
        "compact-drawer", ScenarioData.of("main"), width = 1000, height = 700, view = { drawerOpen = true }, select = intervened,
        landmarks = listOf(hasContentDescription(RailMenuDescription), text("Clear disconnected"), textWith("intervention #3")),
    ),
    ShellScene(
        "compact-collapsed", ScenarioData.of("main"), width = 1000, height = 700, view = { rightCollapsed = true }, select = intervened,
        landmarks = listOf(hasContentDescription(RailMenuDescription), text("TaskListVM"), hasContentDescription(ShowRightPaneDescription)),
    ),
    // The narrowest window with what takes the most room in the status bar.
    ShellScene(
        "compact-refused", ScenarioData("main", ScenarioData.of("main").events + refusedPort), width = 1000, height = 700, select = intervened,
        landmarks = listOf(hasContentDescription(RailMenuDescription), textWith("still on 13229"), text(NetworkToggleLabel)),
    ),
    // A probe turned away, its banner and both actions in the narrowest window.
    ShellScene(
        "compact-rejected", ScenarioData.of("rejected"), width = 1000, height = 700, select = intervened,
        landmarks = listOf(textWith("Rejected a connection from"), text(LatestReleaseLabel), text("Dismiss")),
    ),
    // Both kinds of notice at once, the release's first.
    ShellScene(
        "compact-release", ScenarioData("rejected", ScenarioData.of("rejected").events + aRelease), width = 1000, height = 700, select = intervened,
        landmarks = listOf(textWith("released with VIE 0.4.0"), textWith("Rejected a connection from"), text(ReleaseNotesLabel)),
    ),
    ShellScene(
        "compact-network", ScenarioData("empty", listOf(openToTheNetwork)), width = 1000, height = 700,
        landmarks = listOf(text(NetworkWarning), text("host = \"$ScenarioAddress\"")),
    ),
    ShellScene(
        "compact-empty", ScenarioData.of("empty"), width = 1000, height = 700,
        landmarks = listOf(text("Waiting for an app to connect"), text("No sessions")),
    ),
)

internal val ShellScenes = ShellScreens + ShellViewModelScenes + ShellReleaseScenes + ShellCompactScenes

/** The landmarks of [scene] that nothing composed matches. */
private fun DesktopComposeUiTest.missing(scene: ShellScene): List<SemanticsMatcher> =
    scene.landmarks.filter { onAllNodes(it).fetchSemanticsNodes().isEmpty() }

/**
 * Composes [scene] in the [dark] or the light theme, waits for its landmarks, and gives [block] the
 * window, all in. Fails with the landmarks that never came.
 */
internal fun shellSceneTest(scene: ShellScene, dark: Boolean, block: suspend DesktopComposeUiTest.() -> Unit = {}) =
    inspectorTest(width = scene.width, height = scene.height, data = scene.data) { inspector ->
        val viewState = InspectorViewState().also { it.dark = dark; scene.view(it) }
        scene.select(inspector.selection)
        setContent { InspectorWindow(inspector, viewState) }
        scene.act(this)
        try {
            until { missing(scene).isEmpty() }
        } catch (_: ComposeTimeoutException) {
            throw AssertionError("${scene.name}, ${if (dark) "dark" else "light"}, never showed: ${missing(scene).joinToString { it.description }}")
        }
        waitForIdle()
        block()
    }

/** [scene] in the [dark] or the light theme, as a PNG of the scene's size. */
internal fun renderShellScene(scene: ShellScene, dark: Boolean): ByteArray {
    lateinit var png: ByteArray
    shellSceneTest(scene, dark) {
        png = checkNotNull(Image.makeFromBitmap(captureToImage().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)).bytes
    }
    return png
}
