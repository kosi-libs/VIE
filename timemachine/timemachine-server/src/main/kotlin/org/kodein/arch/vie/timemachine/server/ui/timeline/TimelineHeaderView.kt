package org.kodein.arch.vie.timemachine.server.ui.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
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
import org.kodein.arch.vie.timemachine.protocol.VIEObjectKind
import org.kodein.arch.vie.timemachine.protocol.VIETypeInfo
import org.kodein.arch.vie.timemachine.protocol.VIEViewModelInfo
import org.kodein.arch.vie.timemachine.server.ui.common.clock
import org.kodein.arch.vie.timemachine.server.ui.common.style
import org.kodein.arch.vie.timemachine.server.ui.common.type
import org.kodein.arch.vie.timemachine.server.ui.common.viewModelName
import org.kodein.arch.vie.timemachine.server.ui.designsystem.Chip
import org.kodein.arch.vie.timemachine.server.ui.designsystem.ChipDot
import org.kodein.arch.vie.timemachine.server.ui.designsystem.ChipSize
import org.kodein.arch.vie.timemachine.server.ui.designsystem.ChipSquareDot
import org.kodein.arch.vie.timemachine.server.ui.designsystem.ChipTone
import org.kodein.arch.vie.timemachine.server.ui.designsystem.HorizontalRule
import org.kodein.arch.vie.timemachine.server.ui.designsystem.KindBadge
import org.kodein.arch.vie.timemachine.server.ui.designsystem.SerialName
import org.kodein.arch.vie.timemachine.server.ui.inspector.ViewModelStatus
import org.kodein.arch.vie.timemachine.server.ui.theme.Glyph
import org.kodein.arch.vie.timemachine.server.ui.theme.InspectorDimens
import org.kodein.arch.vie.timemachine.server.ui.theme.InspectorTheme
import org.kodein.arch.vie.timemachine.server.ui.theme.Symbol


// ---- Header ----------------------------------------------------------------------------------

/**
 * Where the timeline's header sits: the pane's margins, and [InspectorDimens.timelineHeaderVerticalPadding]
 * above and below it, the rule under it counted in the space below.
 */
private val TimelineHeaderFrame: Modifier = Modifier
    .fillMaxWidth()
    .padding(
        start = InspectorDimens.paneHorizontalPadding,
        end = InspectorDimens.paneHorizontalPadding,
        top = InspectorDimens.timelineHeaderVerticalPadding,
        bottom = InspectorDimens.timelineHeaderVerticalPadding - InspectorDimens.rule,
    )

@Composable
internal fun TimelineHeaderView(header: TimelineHeader) {
    Column(Modifier.fillMaxWidth()) {
        when (header) {
            is TimelineHeader.ViewModel -> ViewModelHeader(header, TimelineHeaderFrame)
            is TimelineHeader.Session -> SessionHeader(header, TimelineHeaderFrame)
        }
        HorizontalRule()
    }
}

/** A status of the header, after its dot: [dot] square for a ViewModel that closed. */
@Composable
private fun StatusChip(label: String, tone: ChipTone, dot: Shape = CircleShape) {
    Chip(label, tone, leading = { tint -> ChipDot(tint, dot) })
}

@Composable
private fun ViewModelHeader(header: TimelineHeader.ViewModel, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val info = header.info
    // Whether the type info is open: one panel for the three kinds, whichever chip opened it. It is this
    // header's own: the one of another ViewModel starts closed.
    var typeInfoOpen by remember { mutableStateOf(false) }
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    viewModelName(info?.typeName, header.id),
                    style = MaterialTheme.typography.titleMedium, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Chip(if (info == null) "unknown ViewModel" else header.shortId, ChipTone.Neutral, mono = true)
                val label = header.status.label(header.closedAt)
                when (header.status) {
                    ViewModelStatus.Closed -> StatusChip(label, ChipTone.Neutral, ChipSquareDot)
                    ViewModelStatus.SessionDisconnected -> StatusChip(label, ChipTone.Neutral)
                    ViewModelStatus.Identifying -> StatusChip(label, ChipTone.Primary)
                    ViewModelStatus.Alive -> StatusChip(label, ChipTone.Success)
                }
            }
            val sub = when {
                info != null -> "${info.typeName} · id ${header.id} · ${if (header.startSeen) "started" else "first seen"} ${clock(header.since)}"
                header.status == ViewModelStatus.Closed -> "The app no longer knows this ViewModel, so it has closed — no close time, and its type stays unknown."
                else -> "Entries arrived for a ViewModel the inspector didn't know (its start was missed). Asking the app — usually resolved within moments."
            }
            Text(
                sub, maxLines = 1, overflow = TextOverflow.Ellipsis, color = scheme.outline,
                style = if (info != null) InspectorTheme.text.monoSecondary else InspectorTheme.text.body,
            )
        }
        if (info != null) {
            Box {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (kind in VIEObjectKind.entries) {
                        val typeInfo = info.type(kind)
                        TypeChip(kind, typeInfo) { typeInfoOpen = !typeInfoOpen }
                    }
                }
                if (typeInfoOpen) {
                    // Under the chips, its end on theirs, over whatever is below: it takes no room in the header.
                    // It has the keyboard while it is open: Escape closes it, as a click outside does.
                    Popup(
                        alignment = Alignment.TopEnd,
                        offset = with(LocalDensity.current) { IntOffset(0, (InspectorDimens.chipMedium + TypeInfoGap).roundToPx()) },
                        onDismissRequest = { typeInfoOpen = false },
                        properties = PopupProperties(focusable = true),
                        onKeyEvent = { event ->
                            val escape = event.type == KeyEventType.KeyDown && event.key == Key.Escape
                            if (escape) typeInfoOpen = false
                            escape
                        },
                    ) { TypeInfoPopover(info) }
                }
            }
        }
    }
}

@Composable
private fun TypeChip(kind: VIEObjectKind, typeInfo: VIETypeInfo, onClick: () -> Unit) {
    val colors = InspectorTheme.colors
    Chip(
        kind.name, ChipTone.Neutral, outlined = true, size = ChipSize.Medium,
        leading = { ChipDot(kind.style().color(colors)) },
        trailing = {
            Symbol(
                if (typeInfo.isSerializable) Glyph.DataObject else Glyph.TextFields, size = 14.dp,
                tint = if (typeInfo.isSerializable) colors.success else colors.error,
            )
            typeInfo.sealedSubTypes?.let { Text(it.size.toString(), style = InspectorTheme.text.monoMeta, color = MaterialTheme.colorScheme.outline) }
        },
        onClick = onClick,
    )
}

/** How far under the chips the type info opens. */
private val TypeInfoGap = 16.dp

@Composable
private fun TypeInfoPopover(info: VIEViewModelInfo) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.width(InspectorDimens.popover).background(scheme.surfaceContainerHigh, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Type info", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
        for (kind in VIEObjectKind.entries) {
            val typeInfo = info.type(kind)
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    KindBadge(kind)
                    SerialName(typeInfo.typeName, InspectorTheme.text.codeRow, Modifier.weight(1f))
                }
                FlowRow(
                    Modifier.padding(start = 60.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    val ok = typeInfo.isSerializable
                    Chip(if (ok) "JSON · can intervene" else "toString only · can't intervene", if (ok) ChipTone.Success else ChipTone.Error)
                    typeInfo.sealedSubTypes?.forEach { sub -> Chip(sub, ChipTone.Neutral, outlined = true, mono = true) }
                }
            }
        }
    }
}

@Composable
private fun SessionHeader(header: TimelineHeader.Session, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Symbol(Glyph.Lan, size = 22.dp, tint = scheme.onSurfaceVariant)
        Text(header.name, style = MaterialTheme.typography.titleMedium.copy(fontFamily = InspectorTheme.fonts.plex), color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Chip(header.shortId, ChipTone.Neutral, mono = true)
        if (header.connected) StatusChip("connected", ChipTone.Success) else StatusChip("disconnected", ChipTone.Neutral)
        Text(
            "Session · ${header.viewModelCount} ViewModel${if (header.viewModelCount == 1) "" else "s"}",
            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1,
        )
    }
}
