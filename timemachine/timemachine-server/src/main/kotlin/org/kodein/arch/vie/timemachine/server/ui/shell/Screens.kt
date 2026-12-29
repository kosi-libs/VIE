package org.kodein.arch.vie.timemachine.server.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.kodein.arch.vie.timemachine.protocol.TimeMachineConnection
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.model.Reach
import org.kodein.arch.vie.timemachine.server.ui.common.LiveDot
import org.kodein.arch.vie.timemachine.server.ui.designsystem.ButtonSize
import org.kodein.arch.vie.timemachine.server.ui.designsystem.ButtonVariant
import org.kodein.arch.vie.timemachine.server.ui.designsystem.Chip
import org.kodein.arch.vie.timemachine.server.ui.designsystem.ChipSize
import org.kodein.arch.vie.timemachine.server.ui.designsystem.ChipTone
import org.kodein.arch.vie.timemachine.server.ui.designsystem.CopyAction
import org.kodein.arch.vie.timemachine.server.ui.designsystem.HorizontalRule
import org.kodein.arch.vie.timemachine.server.ui.designsystem.InspectorButton
import org.kodein.arch.vie.timemachine.server.ui.designsystem.LinkAction
import org.kodein.arch.vie.timemachine.server.ui.designsystem.rememberCopyFeedback
import org.kodein.arch.vie.timemachine.server.ui.inspector.InspectorPane
import org.kodein.arch.vie.timemachine.server.ui.inspector.LocalInspector
import org.kodein.arch.vie.timemachine.server.ui.theme.Glyph
import org.kodein.arch.vie.timemachine.server.ui.theme.InspectorColors
import org.kodein.arch.vie.timemachine.server.ui.theme.InspectorTheme
import org.kodein.arch.vie.timemachine.server.ui.theme.Symbol


/** No probe has connected yet: [EmptyContent] over where the listener stands, as the store says. */
@Composable
internal fun EmptyScreen() {
    val inspector = LocalInspector.current
    val pane = remember(inspector) { inspector.statusBarPane() }
    InspectorPane(pane) { status -> EmptyContent(status) }
}

/** No probe has connected yet: the address to connect to, and how to add the probe to an app. */
@Composable
internal fun EmptyContent(status: StatusBarVIE.Model) {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(22.dp)) {
            AppLockup()
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Waiting for an app to connect", style = InspectorTheme.text.screenTitle, color = scheme.onSurface)
                AddressLine(status)
            }
            SnippetCard(status.port)
            ReachHelp(status)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Symbol(Glyph.LockOpen, size = 16.dp, tint = scheme.outline)
                Text(
                    if (status.reach == Reach.Network) NetworkWarning else LocalWarning,
                    style = InspectorTheme.text.body.copy(lineHeight = 16.sp), color = scheme.outline,
                )
            }
        }
    }
}

@Composable
private fun AddressLine(status: StatusBarVIE.Model) {
    val scheme = MaterialTheme.colorScheme
    val body = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurfaceVariant)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        val address = status.address
        if (address == null) {
            Text("Starting the listener…", style = body)
        } else {
            LiveDot(true)
            Text("Listening on", style = body)
            Chip(address, ChipTone.Neutral, mono = true, size = ChipSize.Medium)
            CopyAction({ address }, CopyAddressDescription)
            Text(
                buildAnnotatedString {
                    append("· protocol ")
                    withStyle(SpanStyle(fontFamily = InspectorTheme.fonts.mono)) { append(status.protocolVersion.toString()) }
                },
                style = body,
            )
        }
    }
}

/** What the cannot-listen screen of a listener open to the network offers to do instead. */
internal const val ListenOnThisComputerOnly = "Listen on this computer only"

/** What the button beside the port of the cannot-listen screen says. */
internal const val UseThisPort = "Use this port"

/** What the copy glyphs of the screens say they copy. */
internal const val CopyAddressDescription = "Copy the address"
internal const val CopyCommandDescription = "Copy the command"

/** What the empty screen says of a listener open to the network. */
internal const val NetworkWarning =
    "The connection is unencrypted and unauthenticated. The inspector listens on all network interfaces, over IPv4 and, where this computer has it, IPv6: anyone on the network path can read your app's state, and anything that reaches the port can pose as an app. Use it on trusted networks."

/** What it says of a listener bound to this computer. */
internal const val LocalWarning =
    "The connection is unencrypted and unauthenticated. The inspector only listens on this computer, which keeps it off the network, not away from the programs and web pages running here. Turn on Network, below, for a device on Wi-Fi."

/** What an app adds to be observed by an inspector listening on [port], which it has to name only when it is not the usual one. */
private fun probeSnippet(port: Int): String {
    val portArgument = if (port == TimeMachineConnection.port) "" else ", port = $port"
    return """TimeMachine.start(TimeMachineConfig(appName = "MyApp", enabled = isDebugBuild$portArgument))

class TaskListVM : VIEViewModel<…>(
    middlewares = listOf(TimeMachine.middleware()),
)"""
}

private val SnippetKeyword = Regex("\\bclass\\b")

/** [snippet] with its strings and its keywords coloured. */
private fun probeSnippetText(snippet: String, colors: InspectorColors): AnnotatedString = buildAnnotatedString {
    val lines = snippet.lines()
    lines.forEachIndexed { index, line ->
        var rest = line
        while (rest.isNotEmpty()) {
            val quoted = rest.indexOf('"').takeIf { it >= 0 }
            val keyword = SnippetKeyword.find(rest)
            when {
                quoted != null && (keyword == null || quoted < keyword.range.first) -> {
                    val end = rest.indexOf('"', quoted + 1).let { if (it < 0) rest.length - 1 else it }
                    append(rest.substring(0, quoted))
                    withStyle(SpanStyle(color = colors.jsonString)) { append(rest.substring(quoted, end + 1)) }
                    rest = rest.substring(end + 1)
                }
                keyword != null -> {
                    append(rest.substring(0, keyword.range.first))
                    withStyle(SpanStyle(color = colors.jsonLiteral)) { append(keyword.value) }
                    rest = rest.substring(keyword.range.last + 1)
                }
                else -> { append(rest); rest = "" }
            }
        }
        if (index < lines.lastIndex) append("\n")
    }
}

@Composable
private fun SnippetCard(port: Int) {
    val snippet = probeSnippet(port)
    val scheme = MaterialTheme.colorScheme
    val copied = rememberCopyFeedback()
    val colors = InspectorTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxWidth().background(scheme.surfaceContainer, shape).border(1.dp, scheme.outlineVariant, shape)) {
        Row(Modifier.fillMaxWidth().height(34.dp).padding(start = 14.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Add the probe to your app", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Normal), color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            InspectorButton("Copy", onClick = { copied.copy(snippet) }, glyph = copied.glyph, variant = ButtonVariant.Text)
        }
        HorizontalRule()
        Text(
            remember(snippet, colors) { probeSnippetText(snippet, colors) },
            style = InspectorTheme.text.monoTitle.copy(lineHeight = 20.sp), color = scheme.onSurface,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        )
    }
}

/** Whether the inspector runs on Windows, whose commands differ. */
internal val onWindows = System.getProperty("os.name").orEmpty().startsWith("Windows")

/** The command that tells what holds [port]. */
internal fun portHolderCommand(port: Int, windows: Boolean): String =
    if (windows) "netstat -ano | findstr :$port" else "lsof -i :$port"

/**
 * The listener did not start: nothing can connect until it does. A port in use is the one reason the
 * screen can tell what to do about; for any other, it shows the failure's own message. Either way, another
 * port can be asked for.
 */
@Composable
internal fun CannotListenScreen(
    failure: ListenerState.Failed,
    onRetry: () -> Unit,
    onSetPort: (Int) -> Unit,
    onThisComputerOnly: () -> Unit = {},
    windows: Boolean = onWindows,
) {
    val inUse = failure.reason == ListenerState.Failed.Reason.PortInUse
    val message = failure.message
    val scheme = MaterialTheme.colorScheme
    val colors = InspectorTheme.colors
    val port = failure.port
    val command = portHolderCommand(port, windows)
    val bound = "${if (failure.reach == Reach.Network) "0.0.0.0" else "localhost"}:$port"
    val body = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface)
    Box(Modifier.fillMaxSize().padding(40.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(Modifier.size(48.dp).background(colors.errorContainer, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
                Symbol(Glyph.PortableWifiOff, size = 26.dp, tint = colors.error)
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    buildAnnotatedString {
                        append("Can't listen on port ")
                        withStyle(SpanStyle(fontFamily = InspectorTheme.fonts.mono)) { append(port.toString()) }
                    },
                    style = InspectorTheme.text.screenHeadline, color = scheme.onSurface,
                )
                Text(
                    if (inUse) "Another program is already using it — usually a second TimeMachine inspector. No app can connect until the port is free, or until the inspector listens on another one."
                    else "The listener could not start. No app can connect until it does.",
                    style = InspectorTheme.text.emptyTitle.copy(lineHeight = 20.sp), color = scheme.onSurfaceVariant,
                )
            }
            if (inUse) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Step(1) { Text("Close the other inspector window.", style = body) }
                Step(2) {
                    Text("Not sure what holds it? Run", style = body)
                    Chip(command, ChipTone.Neutral, mono = true, size = ChipSize.Medium)
                    CopyAction({ command }, CopyCommandDescription)
                }
                Step(3) { Text("Retry.", style = body) }
            } else Text(
                message, style = InspectorTheme.text.code, color = scheme.onSurface,
                modifier = Modifier.fillMaxWidth().background(scheme.surfaceContainerHigh, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
            )
            InspectorButton("Retry", onClick = onRetry, glyph = Glyph.Refresh, size = ButtonSize.Large)
            PortField(port, UseThisPort, onSetPort)
            // A listener that failed has no toggle in the status bar: the way back is here.
            if (failure.reach == Reach.Network) LinkAction(ListenOnThisComputerOnly, onClick = onThisComputerOnly)
            Text(if (inUse) "$message · $bound" else bound, style = InspectorTheme.text.codeRow, color = scheme.outline)
        }
    }
}

@Composable
private fun Step(number: Int, content: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(number.toString(), style = InspectorTheme.text.monoNumeral, color = MaterialTheme.colorScheme.outline)
        content()
    }
}
