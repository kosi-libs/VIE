package org.kodein.arch.vie.timemachine.server.view

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid
import org.kodein.arch.vie.timemachine.protocol.TimeMachineSession
import org.kodein.arch.vie.timemachine.server.core.TimeMachineEvent
import org.kodein.arch.vie.timemachine.server.core.TimeMachineState
import org.kodein.arch.vie.timemachine.server.fixtures.after
import org.kodein.arch.vie.timemachine.server.fixtures.at
import org.kodein.arch.vie.timemachine.server.fixtures.closed
import org.kodein.arch.vie.timemachine.server.fixtures.hello
import org.kodein.arch.vie.timemachine.server.fixtures.observed
import org.kodein.arch.vie.timemachine.server.fixtures.receive
import org.kodein.arch.vie.timemachine.server.fixtures.seq
import org.kodein.arch.vie.timemachine.server.fixtures.seqs
import org.kodein.arch.vie.timemachine.server.fixtures.started
import org.kodein.arch.vie.timemachine.server.fixtures.t0
import org.kodein.arch.vie.timemachine.server.fixtures.vmInfo
import org.kodein.arch.vie.timemachine.server.model.ConnectionId
import org.kodein.arch.vie.timemachine.server.model.Limits
import org.kodein.arch.vie.timemachine.server.model.Row


class SessionTimelineTest {

    private val c1 = ConnectionId(1)
    private val c2 = ConnectionId(2)
    private val session = TimeMachineSession(Uuid.random(), "App")
    private val a = Uuid.random()
    private val b = Uuid.random()

    private fun connected(limits: Limits = Limits()) = TimeMachineState(limits = limits).on(hello(c1, session)).state

    private fun TimeMachineState.shape(): List<Any> = sessionTimeline(session.id).map {
        when (it) {
            is SessionTimelineEntry.Scoped -> (it.entry as? TimelineEntry.Message)?.row?.sequence?.value ?: (it.viewModelId to it.entry)
            is SessionTimelineEntry.Shared -> it.entry
            is SessionTimelineEntry.Divider -> it.kind
        }
    }

    @Test
    fun anUnknownSessionHasNoTimeline() {
        assertEquals(emptyList(), TimeMachineState().sessionTimeline(session.id))
    }

    @Test
    fun everyViewModelIsMergedBySequenceClosedOnesIncluded() {
        val (state) = connected().after(
            receive(c1, started(a, 0)),
            receive(c1, started(b, 1)),
            receive(c1, observed(a, 2)),
            receive(c1, closed(b, 4)),
            receive(c1, observed(a, 3)),
        )

        assertEquals(listOf<Any>(SessionTimelineEntry.Divider.Kind.Connected, 0L, 1L, 2L, 3L, 4L), state.shape())
        assertEquals(setOf(a, b), state.sessionTimeline(session.id).filterIsInstance<SessionTimelineEntry.Scoped>().map { it.viewModelId }.toSet())
    }

    @Test
    fun aRangeBothViewModelsWereAliveForIsMarkedOnce() {
        val (state) = connected().after(
            receive(c1, started(a, 0)),
            receive(c1, started(b, 1)),
            receive(c1, observed(a, 2)),
            receive(c1, observed(b, 6)),
        )

        val ranges = state.sessionTimeline(session.id).filterIsInstance<SessionTimelineEntry.Shared>()
        assertEquals(1, ranges.size)
        assertEquals(seqs(3, 5), ranges.single().entry.range)
        // Each ViewModel's own timeline has it: the merge drops the duplicate.
        assertEquals(1, state.timeline(session.id, a).count { it is TimelineEntry.PossiblyIncomplete })
        assertEquals(1, state.timeline(session.id, b).count { it is TimelineEntry.PossiblyIncomplete })
        assertEquals(listOf<Any>(SessionTimelineEntry.Divider.Kind.Connected, 0L, 1L, 2L, ranges.single().entry, 6L), state.shape())
    }

    @Test
    fun aRangeOnlyAViewModelWithAnUnseenStartWasAliveForIsShown() {
        val (state) = connected().after(
            receive(c1, started(a, 0)),
            receive(c1, closed(a, 1)),
            receive(c1, observed(b, 3)), // 2, maybe the start of b, missing
        )

        assertEquals(
            listOf<Any>(SessionTimelineEntry.Divider.Kind.Connected, 0L, 1L, TimelineEntry.PossiblyIncomplete(seqs(2, 2)), 3L),
            state.shape(),
        )
    }

    @Test
    fun aRangeNoKnownViewModelWasAliveForIsShown() {
        val (state) = connected().after(
            receive(c1, started(a, 0)),
            receive(c1, closed(a, 1)),
            TimeMachineEvent.Skipped(c1, seq(2)),
            TimeMachineEvent.Skipped(c1, seq(3)),
            receive(c1, started(b, 4)),
        )

        assertEquals(listOf(seqs(2, 3)), state.sessions.getValue(session.id).sequences.missing)
        assertEquals(
            listOf<Any>(SessionTimelineEntry.Divider.Kind.Connected, 0L, 1L, TimelineEntry.PossiblyIncomplete(seqs(2, 3)), 4L),
            state.shape(),
        )
        assertEquals(0, state.timeline(session.id, a).count { it is TimelineEntry.PossiblyIncomplete })
        assertEquals(0, state.timeline(session.id, b).count { it is TimelineEntry.PossiblyIncomplete })
    }

    @Test
    fun aRangeBelowTheOldestRowIsShownWhenAViewModelsTimelineShowsIt() {
        val (state) = connected().after(
            TimeMachineEvent.Skipped(c1, seq(0)),
            receive(c1, observed(a, 1)),
            receive(c1, vmInfo(a)),
        )

        assertEquals(
            listOf<Any>(SessionTimelineEntry.Divider.Kind.Connected, TimelineEntry.PossiblyIncomplete(seqs(0, 0)), 1L),
            state.shape(),
        )
    }

    @Test
    fun aRangeAmongEvictedRowsIsNotShown() {
        val (state) = connected(Limits(maxRows = 1)).after(
            receive(c1, observed(a, 0)),
            receive(c1, observed(a, 3)),
            receive(c1, observed(a, 4)),
        )

        // 1..2 lies between the evicted row 0 and the retained row 4: Evicted covers it.
        assertEquals(listOf(seqs(1, 2)), state.sessions.getValue(session.id).sequences.missing)
        assertEquals(
            listOf<Any>(a to TimelineEntry.Evicted(2), SessionTimelineEntry.Divider.Kind.Connected, 4L),
            state.shape(),
        )
    }

    @Test
    fun topMarkersAreOnePerAffectedViewModelAndNameIt() {
        val (state) = connected(Limits(maxRows = 1)).after(
            receive(c1, observed(a, 5)),
            receive(c1, observed(b, 6)),
            receive(c1, observed(b, 7)),
        )

        val top = state.sessionTimeline(session.id).takeWhile { it is SessionTimelineEntry.Scoped && (it.entry !is TimelineEntry.Message) }
        assertEquals(
            listOf<Any>(
                SessionTimelineEntry.Scoped(a, TimelineEntry.HistoryUnavailable),
                SessionTimelineEntry.Scoped(b, TimelineEntry.HistoryUnavailable),
                SessionTimelineEntry.Scoped(b, TimelineEntry.Evicted(1)),
            ),
            top,
        )
    }

    @Test
    fun aSingleConnectionHasOneConnectedDividerAtTheTop() {
        val (state) = connected().after(receive(c1, started(a, 0)), receive(c1, observed(a, 1)))

        assertEquals(listOf<Any>(SessionTimelineEntry.Divider.Kind.Connected, 0L, 1L), state.shape())
        assertNull((state.sessionTimeline(session.id).first() as SessionTimelineEntry.Divider).after)
    }

    @Test
    fun aDisconnectAndAReconnectAreDividedRightAfterTheirRow() {
        val (state) = connected().after(
            receive(c1, started(a, 0)),
            receive(c1, observed(a, 1)),
            TimeMachineEvent.Disconnected(c1, at(5)),
            hello(c2, session, now = at(9)),
            receive(c2, observed(a, 2)),
        )

        assertEquals(
            listOf<Any>(
                SessionTimelineEntry.Divider.Kind.Connected, 0L, 1L,
                SessionTimelineEntry.Divider.Kind.Disconnected,
                SessionTimelineEntry.Divider.Kind.Reconnected,
                2L,
            ),
            state.shape(),
        )
        val dividers = state.sessionTimeline(session.id).filterIsInstance<SessionTimelineEntry.Divider>()
        assertEquals(listOf(null, seq(1), seq(1)), dividers.map { it.after })
        assertEquals(listOf(t0, at(5), at(9)), dividers.map { it.at })
        assertEquals(listOf(0, 0, 1), dividers.map { it.span }, "the first connection's two edges, then the second's")
    }

    @Test
    fun aDividerWhoseRowIsGoneStillSortsByItsSequence() {
        val (state) = connected(Limits(maxRows = 1)).after(
            receive(c1, observed(a, 0)),
            receive(c1, observed(a, 1)),
            hello(c2, session, now = at(2)),
            receive(c2, observed(a, 2)), // evicts 1, the row the reconnect divider sits after
        )

        assertEquals(
            listOf<Any>(a to TimelineEntry.Evicted(2), SessionTimelineEntry.Divider.Kind.Connected, SessionTimelineEntry.Divider.Kind.Reconnected, 2L),
            state.shape(),
        )
        val reconnected = state.sessionTimeline(session.id).filterIsInstance<SessionTimelineEntry.Divider>().last()
        assertEquals(seq(1), reconnected.after)
    }

    @Test
    fun theEntryOfADividerIsNull() {
        assertNull(SessionTimelineEntry.Divider(SessionTimelineEntry.Divider.Kind.Connected, t0, null, span = 0).timelineEntry)
    }

    @Test
    fun theEntryOfARowOrARangeIsTheOneItCarries() {
        val row = TimelineEntry.Message(Row(observed(a, 0), 10))
        val range = TimelineEntry.PossiblyIncomplete(seqs(1, 2))

        assertEquals(row, SessionTimelineEntry.Scoped(a, row).timelineEntry)
        assertEquals(range, SessionTimelineEntry.Shared(range).timelineEntry)
    }
}
