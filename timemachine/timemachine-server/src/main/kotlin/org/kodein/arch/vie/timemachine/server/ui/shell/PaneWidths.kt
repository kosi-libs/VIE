package org.kodein.arch.vie.timemachine.server.ui.shell

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.kodein.arch.vie.timemachine.server.ui.inspector.InspectorViewState
import org.kodein.arch.vie.timemachine.server.ui.theme.InspectorDimens


/** What the centre pane keeps for itself, so the sessions and the right pane can be dragged. */
private val MinCentre = 300.dp

// What each pane is given of [total], and what a drag does to it. A drag is several movements, and those that
// arrive between two frames all reach a splitter's callback before it is composed again: it must not hold a
// width from the last composition, which the first movement already made stale. The width a movement starts from
// is the one now shown, read here from the view state, never the raw width, which a narrow window may have
// clamped: dragging from that one would move nothing until it came back within the range.

internal fun InspectorViewState.shownSessionsWidth(total: Dp): Dp =
    sessionsWidth.coerceIn(InspectorDimens.minSessionsPane, widest(total - rightWidth - MinCentre, InspectorDimens.minSessionsPane))

internal fun InspectorViewState.shownRightWidth(total: Dp): Dp =
    rightWidth.coerceIn(InspectorDimens.minRightPane, widest(total - shownSessionsWidth(total) - MinCentre, InspectorDimens.minRightPane))

/** Moves the sessions pane's splitter by [delta], to the right if positive. */
internal fun InspectorViewState.dragSessions(delta: Dp, total: Dp) {
    val right = shownRightWidth(total)
    sessionsWidth = (shownSessionsWidth(total) + delta).coerceIn(InspectorDimens.minSessionsPane, widest(total - right - MinCentre, InspectorDimens.minSessionsPane))
}

/** Moves the right pane's splitter by [delta], to the right if positive: the pane gets narrower. */
internal fun InspectorViewState.dragRight(delta: Dp, total: Dp) {
    val sessions = shownSessionsWidth(total)
    rightWidth = (shownRightWidth(total) - delta).coerceIn(InspectorDimens.minRightPane, widest(total - sessions - MinCentre, InspectorDimens.minRightPane))
}

/** What the compact layout's right pane may take of [total]: what the rail and the centre pane leave. */
private fun compactRoom(total: Dp): Dp = widest(total - InspectorDimens.navigationRail - MinCentre, InspectorDimens.minRightPane)

internal fun InspectorViewState.shownCompactRightWidth(total: Dp): Dp = compactRightWidth.coerceIn(InspectorDimens.minRightPane, compactRoom(total))

/** Moves the compact right pane's splitter by [delta], to the right if positive: the pane gets narrower. */
internal fun InspectorViewState.dragCompactRight(delta: Dp, total: Dp) {
    compactRightWidth = (shownCompactRightWidth(total) - delta).coerceIn(InspectorDimens.minRightPane, compactRoom(total))
}

/** [max], but never under [min]: a narrow window overflows rather than inverting the range. */
private fun widest(max: Dp, min: Dp): Dp = if (max < min) min else max
