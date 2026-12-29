package org.kodein.arch.vie.timemachine.server.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.model.Reach
import org.kodein.arch.vie.timemachine.server.ui.common.LocalCompact
import org.kodein.arch.vie.timemachine.server.ui.designsystem.ChipTone
import org.kodein.arch.vie.timemachine.server.ui.designsystem.HorizontalRule
import org.kodein.arch.vie.timemachine.server.ui.designsystem.IconAction
import org.kodein.arch.vie.timemachine.server.ui.designsystem.ToggleChip
import org.kodein.arch.vie.timemachine.server.ui.inspector.InspectorPane
import org.kodein.arch.vie.timemachine.server.ui.inspector.LocalInspector
import org.kodein.arch.vie.timemachine.server.ui.inspector.LocalInspectorViewState
import org.kodein.arch.vie.timemachine.server.ui.theme.Glyph
import org.kodein.arch.vie.timemachine.server.ui.theme.InspectorDimens
import org.kodein.arch.vie.timemachine.server.ui.theme.InspectorTheme
import org.kodein.arch.vie.timemachine.server.ui.theme.Symbol


/** The bottom bar of the window: [StatusBarContent] over what the store holds, its theme toggle the window's. */
@Composable
internal fun StatusBar() {
    val inspector = LocalInspector.current
    val viewState = LocalInspectorViewState.current
    val pane = remember(inspector) { inspector.statusBarPane() }
    InspectorPane(pane) { status ->
        StatusBarContent(status, dark = viewState.dark, onToggleTheme = { viewState.dark = !viewState.dark }, onIntent = { post(it) })
    }
}

/** What the theme's glyph says a click on it does: it shows the theme the window is in. */
internal const val LightThemeDescription = "Switch to the light theme"
internal const val DarkThemeDescription = "Switch to the dark theme"

/** What the toggle that opens the listener to the network, or closes it, says. */
internal const val NetworkToggleLabel = "Network"

/** What the glyph that forgets a refusal says it is. */
internal const val DismissRefusalDescription = "Dismiss"

/** What the glyph that opens the connection settings says it is. */
internal const val ConnectionSettingsDescription = "Connection settings"

/**
 * The bottom bar: where the inspector listens, the security reminder, the connection controls, the key hints,
 * the sessions and the theme. In the compact layout ([LocalCompact]) the reminder is shortened and the key
 * hints are left out. What was refused takes the place of the key hints, and of the protocol's version.
 */
@Composable
internal fun StatusBarContent(
    status: StatusBarVIE.Model,
    dark: Boolean,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier,
    onIntent: (StatusBarVIE.Intent) -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val compact = LocalCompact.current
    Column(modifier.fillMaxWidth().background(scheme.surfaceDim)) {
        HorizontalRule()
        Row(
            Modifier.fillMaxWidth().height(InspectorDimens.statusBar).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Listening(status)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                Symbol(Glyph.LockOpen, size = 14.dp, tint = scheme.outline)
                val reminder = when {
                    compact -> CompactSecurityReminder
                    status.reach == Reach.Network -> SecurityReminder
                    else -> LocalSecurityReminder
                }
                Text(reminder, style = StatusText, color = scheme.outline, maxLines = 1)
            }
            // A listener that failed has its own screen for this.
            if (status.listener is ListenerState.Listening) ConnectionControls(status, onIntent)
            // What was refused, or else the key hints, in what room is left: measured after the rest of the bar,
            // they are cut when there is not enough, and nothing after them is.
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                val listening = status.listener as? ListenerState.Listening
                val refused = listening?.refused
                if (refused != null) {
                    Refusal(refusalSummary(refused, listening), onDismiss = { onIntent(StatusBarVIE.Intent.DismissRefusal) })
                } else if (status.sessions > 0 && !compact) {
                    Text(
                        "↑↓ step · ⏎ expand · E edit & intervene · F follow",
                        style = InspectorTheme.text.monoMeta, color = scheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                if (status.sessions == 0) "No sessions" else "${status.connectedSessions} of ${status.sessions} sessions connected",
                style = StatusText, color = scheme.onSurfaceVariant, maxLines = 1,
            )
            IconAction(
                if (dark) Glyph.DarkMode else Glyph.LightMode,
                description = if (dark) LightThemeDescription else DarkThemeDescription,
                onClick = onToggleTheme, size = 15.dp, tint = scheme.outline,
            )
        }
    }
}

/** Why the last change of the listener was refused, and what forgets it. */
@Composable
private fun Refusal(summary: String, onDismiss: () -> Unit) {
    val error = InspectorTheme.colors.error
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(summary, style = StatusText, color = error, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        IconAction(Glyph.Close, description = DismissRefusalDescription, onClick = onDismiss, modifier = Modifier.size(NetworkToggleHeight), size = 13.dp, tint = error)
    }
}

/**
 * The toggle that opens the listener to the network, and the connection settings. Opening it to the network
 * opens the settings too: they say what to give the app on the other device.
 */
@Composable
private fun ConnectionControls(status: StatusBarVIE.Model, onIntent: (StatusBarVIE.Intent) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    var settingsOpen by remember { mutableStateOf(false) }
    val network = status.reach == Reach.Network
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        ToggleChip(
            NetworkToggleLabel, selected = network, tone = ChipTone.Primary,
            // Lower than a filter's chip: the bar is no higher than one.
            modifier = Modifier.height(NetworkToggleHeight),
            onClick = {
                if (!network) settingsOpen = true
                onIntent(StatusBarVIE.Intent.SetReach(if (network) Reach.ThisComputer else Reach.Network))
            },
        )
        Box {
            IconAction(Glyph.Lan, description = ConnectionSettingsDescription, onClick = { settingsOpen = !settingsOpen }, size = 15.dp, tint = scheme.outline)
            if (settingsOpen) {
                // Above the bar, over whatever is there. It has the keyboard while it is open: Escape closes it,
                // as a click outside does.
                Popup(
                    alignment = Alignment.BottomStart,
                    offset = with(LocalDensity.current) { IntOffset(0, -InspectorDimens.statusBar.roundToPx()) },
                    onDismissRequest = { settingsOpen = false },
                    properties = PopupProperties(focusable = true),
                    onKeyEvent = { event ->
                        val escape = event.type == KeyEventType.KeyDown && event.key == Key.Escape
                        if (escape) settingsOpen = false
                        escape
                    },
                ) { ConnectionPanel(status, onIntent) }
            }
        }
    }
}

@Composable
private fun Listening(status: StatusBarVIE.Model) {
    val scheme = MaterialTheme.colorScheme
    val colors = InspectorTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(if (status.listener is ListenerState.Failed) colors.error else colors.success, CircleShape))
        when (val listener = status.listener) {
            is ListenerState.Starting -> Text("Starting…", style = StatusText, color = scheme.onSurfaceVariant)
            is ListenerState.Failed -> {
                val why = when (listener.reason) {
                    ListenerState.Failed.Reason.PortInUse -> "is in use"
                    ListenerState.Failed.Reason.Other -> "could not be opened"
                }
                Text("Not listening — port ${listener.port} $why", style = StatusText, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            is ListenerState.Listening -> {
                Text("Listening on", style = StatusText, color = scheme.onSurfaceVariant, maxLines = 1)
                Text(status.address.orEmpty(), style = InspectorTheme.text.monoSecondary, color = scheme.onSurface, maxLines = 1)
                // Left out while a refusal is shown: at the narrowest full layout, an open listener's reminder
                // would not leave the refusal the room for its first clause.
                if (listener.refused == null) Text("· protocol ${status.protocolVersion}", style = StatusText, color = scheme.outline, maxLines = 1)
            }
        }
    }
}

internal const val SecurityReminder = "Unencrypted · unauthenticated · all network interfaces"

/** [SecurityReminder] while the listener is bound to this computer only. */
internal const val LocalSecurityReminder = "Unencrypted · unauthenticated · this computer only"

/** What the compact layout keeps of [SecurityReminder]. */
internal const val CompactSecurityReminder = "Unencrypted"

private val NetworkToggleHeight = 20.dp

private val StatusText @Composable get() = InspectorTheme.text.note
