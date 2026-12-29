package org.kodein.arch.vie.timemachine.server.ui.shell

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import org.kodein.arch.vie.timemachine.protocol.TimeMachineConnection
import org.kodein.arch.vie.timemachine.server.model.Release
import org.kodein.arch.vie.timemachine.server.ui.common.clock
import org.kodein.arch.vie.timemachine.server.ui.common.shortSessionId
import org.kodein.arch.vie.timemachine.server.ui.designsystem.Banner
import org.kodein.arch.vie.timemachine.server.ui.designsystem.CalloutTone
import org.kodein.arch.vie.timemachine.server.ui.designsystem.LinkAction
import org.kodein.arch.vie.timemachine.server.ui.theme.Glyph
import org.kodein.arch.vie.timemachine.server.ui.theme.InspectorTheme


/** Where the latest inspector is published. */
internal const val LatestReleaseUrl = "https://github.com/kosi-libs/VIE/releases/latest"

/** The documentation's table of the inspector each protocol needs. Inspectors in use link here: the address stays. */
internal const val VersionsUrl = "https://kosi-libs.org/vie/latest/timemachine/protocol.html#versions"

internal const val LatestReleaseLabel = "Latest release"
internal const val CompatibleVersionsLabel = "Compatible versions"
internal const val ReleaseNotesLabel = "Release notes"

/** A link to [url] from a banner: [open] opens it in the browser, and [unopened] tells that nothing could. */
private class BrowserLink(val url: String, val open: () -> Unit, val unopened: Boolean)

@Composable
private fun rememberBrowserLink(url: String): BrowserLink {
    val uriHandler = LocalUriHandler.current
    var unopened by remember(url) { mutableStateOf(false) }
    return BrowserLink(url, { unopened = runCatching { uriHandler.openUri(url) }.isFailure }, unopened)
}

/** The address of [link] once nothing could open it, as on a desktop with no browser set: to be copied. */
@Composable
private fun UnopenedAddress(link: BrowserLink) {
    if (!link.unopened) return
    SelectionContainer {
        Text("No browser could open ${link.url}", style = InspectorTheme.text.note, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A newer inspector was released: [onDismiss] hides the notice until the next launch. */
@Composable
internal fun ReleaseBanner(release: Release, onDismiss: () -> Unit) {
    val link = rememberBrowserLink(release.notes)
    val actions: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LinkAction(ReleaseNotesLabel, onClick = link.open)
            LinkAction("Dismiss", onClick = onDismiss)
        }
    }
    Banner(CalloutTone.Neutral, Glyph.Campaign, action = actions) {
        Text(
            "A newer inspector was released with VIE ${release.vie}.",
            style = InspectorTheme.text.bodyEmphasis,
            color = MaterialTheme.colorScheme.onSurface,
        )
        UnopenedAddress(link)
    }
}

/**
 * A probe that speaks another protocol was turned away: [onDismiss] hides it until a new session does the
 * same. The banner links where to find an inspector for it: the latest release for a newer probe, the
 * table of versions for an older one.
 */
@Composable
internal fun RejectionBanner(notice: RejectionNotice, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val colors = InspectorTheme.colors
    val mono = InspectorTheme.fonts.mono
    val newer = notice.protocolVersion > TimeMachineConnection.protocolVersion
    val link = rememberBrowserLink(if (newer) LatestReleaseUrl else VersionsUrl)
    val actions: @Composable () -> Unit = {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LinkAction(
                if (newer) LatestReleaseLabel else CompatibleVersionsLabel,
                onClick = link.open,
                color = colors.error,
            )
            LinkAction("Dismiss", onClick = onDismiss, color = colors.error)
        }
    }
    Banner(CalloutTone.Error, Glyph.Block, action = actions) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.Bottom,
        ) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append("Rejected a connection from ${notice.name}") }
                    append(" ")
                    withStyle(SpanStyle(fontFamily = mono, fontSize = InspectorTheme.text.codeRow.fontSize, color = scheme.onSurfaceVariant)) { append(shortSessionId(notice.sessionId)) }
                    append(" — ${notice.name} uses protocol ")
                    withStyle(SpanStyle(fontFamily = mono)) { append(notice.protocolVersion.toString()) }
                    append(", this inspector speaks ")
                    withStyle(SpanStyle(fontFamily = mono)) { append(TimeMachineConnection.protocolVersion.toString()) }
                    append(if (newer) ". Update this inspector." else ". Update the app's VIE dependency, or run an older inspector.")
                },
                style = InspectorTheme.text.bodyEmphasis,
                color = scheme.onSurface,
            )
            Text(
                buildAnnotatedString {
                    append("Still retrying · ")
                    withStyle(SpanStyle(fontFamily = mono)) { append(notice.attempts.toString()) }
                    append(if (notice.attempts == 1) " attempt · last " else " attempts · last ")
                    withStyle(SpanStyle(fontFamily = mono)) { append(clock(notice.lastAttemptAt)) }
                },
                style = InspectorTheme.text.note, color = scheme.onSurfaceVariant,
            )
            UnopenedAddress(link)
        }
    }
}

/** Shown over the timeline of a session that went away: what was recorded stays readable. */
@Composable
internal fun DisconnectedBanner(notice: DisconnectedNotice, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Banner(CalloutTone.Neutral, Glyph.PowerOff, modifier) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = scheme.onSurface)) {
                    append("${notice.name} disconnected${notice.disconnectedAt?.let { " at ${clock(it)}" }.orEmpty()}.")
                }
                append(" The timeline stays readable. If ${notice.name} reconnects with the same id, it picks up here.")
            },
            style = InspectorTheme.text.bodyEmphasis,
            color = scheme.onSurfaceVariant,
        )
    }
}
