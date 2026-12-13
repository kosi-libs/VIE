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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.kodein.arch.vie.timemachine.protocol.TimeMachineConnection
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.ui.common.LocalCompact
import org.kodein.arch.vie.timemachine.server.ui.inspector.InspectorPane
import org.kodein.arch.vie.timemachine.server.ui.inspector.LocalInspector
import org.kodein.arch.vie.timemachine.server.ui.inspector.LocalInspectorViewState
import org.kodein.arch.vie.timemachine.server.ui.designsystem.HorizontalRule
import org.kodein.arch.vie.timemachine.server.ui.designsystem.IconAction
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
        StatusBarContent(status, dark = viewState.dark, onToggleTheme = { viewState.dark = !viewState.dark })
    }
}

/** What the theme's glyph says a click on it does: it shows the theme the window is in. */
internal const val LightThemeDescription = "Switch to the light theme"
internal const val DarkThemeDescription = "Switch to the dark theme"

/**
 * The bottom bar: where the inspector listens, the security reminder, the key hints, the sessions and the
 * theme. In the compact layout ([LocalCompact]) the reminder is shortened and the key hints are left out.
 */
@Composable
internal fun StatusBarContent(status: StatusBarVIE.Model, dark: Boolean, onToggleTheme: () -> Unit, modifier: Modifier = Modifier) {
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
                Text(if (compact) CompactSecurityReminder else SecurityReminder, style = StatusText, color = scheme.outline, maxLines = 1)
            }
            Box(Modifier.weight(1f))
            if (status.sessions > 0 && !compact) {
                Text("↑↓ step · ⏎ expand · E edit & intervene · F follow", style = InspectorTheme.text.monoMeta, color = scheme.outline, maxLines = 1)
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

@Composable
private fun Listening(status: StatusBarVIE.Model) {
    val scheme = MaterialTheme.colorScheme
    val colors = InspectorTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(if (status.listener is ListenerState.Failed) colors.error else colors.success, CircleShape))
        when (val listener = status.listener) {
            ListenerState.Starting -> Text("Starting…", style = StatusText, color = scheme.onSurfaceVariant)
            is ListenerState.Failed -> {
                val why = when (listener.reason) {
                    ListenerState.Failed.Reason.PortInUse -> "is in use"
                    ListenerState.Failed.Reason.Other -> "could not be opened"
                }
                Text("Not listening — port ${TimeMachineConnection.port} $why", style = StatusText, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            is ListenerState.Listening -> {
                Text("Listening on", style = StatusText, color = scheme.onSurfaceVariant, maxLines = 1)
                Text(status.address.orEmpty(), style = InspectorTheme.text.monoSecondary, color = scheme.onSurface, maxLines = 1)
                Text("· protocol ${status.protocolVersion}", style = StatusText, color = scheme.outline, maxLines = 1)
            }
        }
    }
}

internal const val SecurityReminder = "Unencrypted · unauthenticated · all network interfaces"

/** What the compact layout keeps of [SecurityReminder]. */
internal const val CompactSecurityReminder = "Unencrypted"

private val StatusText @Composable get() = InspectorTheme.text.note
