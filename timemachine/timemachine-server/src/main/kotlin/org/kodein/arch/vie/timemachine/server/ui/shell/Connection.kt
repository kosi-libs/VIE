package org.kodein.arch.vie.timemachine.server.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.kodein.arch.vie.timemachine.protocol.TimeMachineConnection
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.model.Reach
import org.kodein.arch.vie.timemachine.server.model.UserPorts
import org.kodein.arch.vie.timemachine.server.ui.designsystem.ButtonVariant
import org.kodein.arch.vie.timemachine.server.ui.designsystem.Chip
import org.kodein.arch.vie.timemachine.server.ui.designsystem.ChipSize
import org.kodein.arch.vie.timemachine.server.ui.designsystem.ChipTone
import org.kodein.arch.vie.timemachine.server.ui.designsystem.CopyAction
import org.kodein.arch.vie.timemachine.server.ui.designsystem.HorizontalRule
import org.kodein.arch.vie.timemachine.server.ui.designsystem.InspectorButton
import org.kodein.arch.vie.timemachine.server.ui.designsystem.LinkAction
import org.kodein.arch.vie.timemachine.server.ui.theme.InspectorDimens
import org.kodein.arch.vie.timemachine.server.ui.theme.InspectorTheme


/** What closes the listener to the network, and opens it, from the connection settings. */
internal const val CloseToTheNetwork = "Close to the network"
internal const val OpenToTheNetwork = "Open to the network"

/** What the port's field says it is. */
internal const val PortFieldDescription = "Port"

/** What the copy glyphs beside the lines another device needs say they copy. */
internal const val CopyHostDescription = "Copy the configuration"

/** What a `TimeMachineConfig` on another device is given to reach [address]: the port only when it is not the usual one. */
internal fun hostArguments(address: String, port: Int): String =
    if (port == TimeMachineConnection.port) "host = \"$address\"" else "host = \"$address\", port = $port"

/** The command that brings this computer's port to an Android emulator, or to an Android device over USB. */
internal fun reverseCommand(port: Int): String = "adb reverse tcp:$port tcp:$port"

/** What was refused of [listening], in one line. */
internal fun refusalSummary(refused: ListenerState.Refused, listening: ListenerState.Listening): String {
    val why = when (refused.reason) {
        ListenerState.Failed.Reason.PortInUse -> "Port ${refused.port} is in use"
        ListenerState.Failed.Reason.Other -> refused.message
    }
    // What did not change comes first where it matters most: a listener left open to the network.
    return when {
        refused.reach == listening.reach -> "$why — still on ${listening.port}"
        refused.reach == Reach.Network -> "$why — still closed to the network"
        else -> "Still open to the network — $why"
    }
}

/** What the connection settings show: who can connect and how, and the port. */
@Composable
internal fun ConnectionPanel(status: StatusBarVIE.Model, onIntent: (StatusBarVIE.Intent) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.width(ConnectionPanelWidth).background(scheme.surfaceContainerHigh, shape)
            .border(InspectorDimens.outline, scheme.outlineVariant, shape).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Connection", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
        ReachHelp(status)
        // The settings cover the bar's toggle: a click outside only closes them.
        if (status.listener is ListenerState.Listening) {
            val network = status.reach == Reach.Network
            LinkAction(
                if (network) CloseToTheNetwork else OpenToTheNetwork,
                onClick = { onIntent(StatusBarVIE.Intent.SetReach(if (network) Reach.ThisComputer else Reach.Network)) },
            )
        }
        HorizontalRule()
        PortField(status.port, "Apply", onSet = { onIntent(StatusBarVIE.Intent.SetPort(it)) })
        (status.listener as? ListenerState.Listening)?.let { listening ->
            listening.refused?.let { Text(refusalSummary(it, listening), style = InspectorTheme.text.note, color = InspectorTheme.colors.error) }
        }
    }
}

/**
 * How an app reaches the listener: through `adb reverse` while it is bound to this computer, and at one of
 * its addresses once it is open to the network.
 */
@Composable
internal fun ReachHelp(status: StatusBarVIE.Model, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val note = InspectorTheme.text.note
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        when (status.reach) {
            Reach.ThisComputer -> {
                Text("An Android emulator, or an Android device over USB, reaches this computer through:", style = note, color = scheme.onSurfaceVariant)
                CopyLine(reverseCommand(status.port), CopyCommandDescription)
            }
            Reach.Network -> {
                val addresses = status.addresses
                when {
                    addresses == null -> Unit
                    addresses.isEmpty() -> Text("No network address found on this computer.", style = note, color = scheme.onSurfaceVariant)
                    else -> {
                        Text("Give an app on another device:", style = note, color = scheme.onSurfaceVariant)
                        for (address in addresses) CopyLine(hostArguments(address, status.port), CopyHostDescription)
                    }
                }
                Text("An app that is already running may take up to 30 s to connect.", style = note, color = scheme.outline)
            }
        }
    }
}

@Composable
private fun CopyLine(text: String, description: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Chip(text, ChipTone.Neutral, mono = true, size = ChipSize.Medium)
        CopyAction({ text }, description)
    }
}

/**
 * A port to type, and the button, [action], that asks for it with [onSet]. Only a port of [UserPorts] other
 * than the [current] one can be asked for.
 */
@Composable
internal fun PortField(current: Int, action: String, onSet: (Int) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    var text by remember(current) { mutableStateOf(current.toString()) }
    val typed = text.toIntOrNull()?.takeIf { it in UserPorts }
    val asked = typed?.takeIf { it != current }
    val ask = { asked?.let(onSet) }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Port", style = InspectorTheme.text.note, color = scheme.onSurfaceVariant)
        BasicTextField(
            value = text,
            onValueChange = { value -> text = value.filter { it in '0'..'9' }.take(5) },
            singleLine = true,
            textStyle = InspectorTheme.text.code.copy(color = scheme.onSurface),
            cursorBrush = SolidColor(scheme.primary),
            modifier = Modifier.width(72.dp)
                .border(InspectorDimens.outline, if (typed == null) InspectorTheme.colors.error else scheme.outline, MaterialTheme.shapes.small)
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .onPreviewKeyEvent { event ->
                    val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
                    if (enter && event.type == KeyEventType.KeyDown) ask()
                    enter
                }
                .semantics { contentDescription = PortFieldDescription },
        )
        InspectorButton(action, onClick = { ask() }, variant = ButtonVariant.Outlined, enabled = asked != null)
        if (typed == null) Text("${UserPorts.first} – ${UserPorts.last}", style = InspectorTheme.text.note, color = InspectorTheme.colors.error)
    }
}

private val ConnectionPanelWidth = 420.dp
