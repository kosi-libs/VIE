package org.kodein.arch.vie.timemachine.server.transport

import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assume.assumeTrue
import org.kodein.arch.vie.timemachine.protocol.TimeMachineServerMessage
import org.kodein.arch.vie.timemachine.protocol.TimeMachineSession
import org.kodein.arch.vie.timemachine.server.core.TimeMachineEvent
import org.kodein.arch.vie.timemachine.server.fixtures.seq
import org.kodein.arch.vie.timemachine.server.fixtures.started
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.model.Reach
import org.kodein.arch.vie.timemachine.server.store.TimeMachineStore


/** The inspectors a test opens, and what closes them all. */
private class Inspectors(private val scope: CoroutineScope) {
    private val servers = mutableListOf<TimeMachineServer>()

    /** The ports each server was asked to remember, in order. */
    val remembered = mutableListOf<Int>()

    /**
     * Every state the stores were told their listener is in, in order: a store publishes its state once
     * per batch of events, and may never show a state the next one replaced.
     */
    val reported: MutableList<ListenerState> = CopyOnWriteArrayList()

    fun new(port: Int): Pair<TimeMachineStore, TimeMachineServer> {
        val connections = TimeMachineConnections(scope, closeTimeout = 1.seconds)
        val store = TimeMachineStore(
            scope, interventionTimeout = 200.milliseconds,
            reduce = { events ->
                events.filterIsInstance<TimeMachineEvent.ListenerChanged>().forEach { reported += it.listener }
                on(events)
            },
            execute = connections::execute,
        )
        val server = TimeMachineServer(store, connections, port = port, rememberPort = { remembered += it }, handshakeTimeout = 500.milliseconds)
        servers += server
        return store to server
    }

    fun close() = servers.forEach { it.stop() }
}

private fun inspectors(block: suspend Inspectors.() -> Unit) = runBlocking {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val inspectors = Inspectors(scope)
    try {
        withTimeout(20.seconds) { inspectors.block() }
    } finally {
        inspectors.close()
        scope.cancel()
    }
}

private suspend fun TimeMachineStore.listener(predicate: (ListenerState) -> Boolean = { it !is ListenerState.Starting }): ListenerState =
    state.first { predicate(it.listener) }.listener

private suspend fun TimeMachineStore.listening(predicate: (ListenerState.Listening) -> Boolean = { true }): ListenerState.Listening =
    assertIs(listener { it is ListenerState.Listening && predicate(it) })

/** The listener: who can reach it, the port it takes, and what a change that cannot be made leaves. */
class ListenerTest {

    private val session = TimeMachineSession(Uuid.random(), "App")

    @Test
    fun aNewInspectorAnswersOnThisComputerOnly() = inspectors {
        val (store, server) = new(freePort())
        server.start()

        val listening = store.listening()
        assertEquals(Reach.ThisComputer, listening.reach)
        assertTrue(answers("127.0.0.1", listening.port))
        if (hasIpv6()) assertTrue(answers("::1", listening.port))
        assertFalse(answers(networkAddress(), listening.port))
    }

    @Test
    fun openedToTheNetworkItAnswersAtItsAddressUntilItIsClosedAgain() = inspectors {
        val address = networkAddress()
        val (store, server) = new(freePort())
        server.start()
        val port = store.listening().port

        server.setReach(Reach.Network)
        assertEquals(port, store.listening { it.reach == Reach.Network }.port)
        assertTrue(answers(address, port))

        server.setReach(Reach.ThisComputer)
        assertEquals(port, store.listening { it.reach == Reach.ThisComputer }.port)
        assertFalse(answers(address, port))
        assertNull(store.listening().refused)
    }

    @Test
    fun openedToTheNetworkItAlsoAnswersOverIpv6() = inspectors {
        assumeTrue("This computer has no IPv6 loopback", hasIpv6())
        val (store, server) = new(freePort())
        server.start()
        val port = store.listening().port

        server.setReach(Reach.Network)
        store.listening { it.reach == Reach.Network }

        // Its one address is `0.0.0.0`: what answers at `::1` is that socket, taking both families.
        assertTrue(answers("::1", port))
    }

    @Test
    fun aChangeOfReachCutsTheProbesWhichConnectAgain() = inspectors {
        val (store, server) = new(freePort())
        server.start()
        val port = store.listening().port
        FakeProbe(port).use { probe ->
            val connection = probe.welcomed(session)

            server.setReach(Reach.Network)

            assertNull(withTimeout(5.seconds) { runCatching { connection.receive() }.getOrNull() })
            store.state.first { it.sessions[session.id]?.isConnected == false }
            probe.welcomed(session)
            store.state.first { it.sessions[session.id]?.isConnected == true }
        }
    }

    @Test
    fun aPortAnotherInspectorHoldsOnTheNetworkIsInUseForOneOnThisComputer() = inspectors {
        val port = freePort()
        val (firstStore, first) = new(port)
        first.start()
        first.setReach(Reach.Network)
        firstStore.listening { it.reach == Reach.Network }

        val (store, second) = new(port)
        second.start()

        val failed = assertIs<ListenerState.Failed>(store.listener())
        assertEquals(ListenerState.Failed.Reason.PortInUse, failed.reason)
        assertEquals(port, failed.port)
    }

    @Test
    fun aPortAnInspectorHoldsOnThisComputerIsInUseForOneOpeningToTheNetwork() = inspectors {
        val port = freePort()
        val (_, first) = new(port)
        first.start()

        val other = freePort()
        val (store, second) = new(other)
        second.start()
        second.setReach(Reach.Network)
        second.setPort(port)

        val refused = assertNotNull(store.listening { it.refused != null }.refused)
        assertEquals(ListenerState.Refused(port, Reach.Network, ListenerState.Failed.Reason.PortInUse, refused.message), refused)
    }

    @Test
    fun aNewPortIsListenedOnAndRememberedForTheNextLaunch() = inspectors {
        val (store, server) = new(freePort())
        server.start()
        val wanted = freePort()

        server.setPort(wanted)

        assertEquals(wanted, store.listening { it.port == wanted }.port)
        assertTrue(answers("127.0.0.1", wanted))
        assertEquals(listOf(wanted), remembered)

        val (nextStore, next) = new(remembered.last())
        server.stop()
        // Not at once: stopping does not wait for the port to be left, and the next inspector asks
        // both addresses.
        while (answers("127.0.0.1", wanted) || answers("::1", wanted)) delay(20.milliseconds)
        next.start()
        assertEquals(wanted, nextStore.listening().port)
    }

    @Test
    fun aPortThatIsTakenIsRefusedAndTheListenerStaysWhereItWas() = inspectors {
        val (store, server) = new(freePort())
        server.start()
        val before = store.listening().port
        ServerSocket(0).use { taken ->
            server.setPort(taken.localPort)

            val listening = store.listening { it.refused != null }
            assertEquals(before, listening.port)
            assertEquals(taken.localPort, listening.refused?.port)
            assertEquals(ListenerState.Failed.Reason.PortInUse, listening.refused?.reason)
            assertTrue(answers("127.0.0.1", before))
            assertEquals(emptyList(), remembered)
        }
    }

    @Test
    fun aListenerThatFailedListensOnAnotherPort() = inspectors {
        ServerSocket(0).use { taken ->
            val (store, server) = new(taken.localPort)
            server.start()
            assertIs<ListenerState.Failed>(store.listener())
            val wanted = freePort()

            server.setPort(wanted)

            assertEquals(wanted, store.listening().port)
            assertEquals(listOf(wanted), remembered)
        }
    }

    @Test
    fun aPortAskedOfAFailedListenerIsRememberedOnceItListens() = inspectors {
        ServerSocket(0).use { taken ->
            ServerSocket(freePort()).use { wanted ->
                val (store, server) = new(taken.localPort)
                server.start()
                store.listener { it is ListenerState.Failed }

                server.setPort(wanted.localPort)
                val failed = assertIs<ListenerState.Failed>(store.listener { it is ListenerState.Failed && it.port == wanted.localPort })
                assertEquals(emptyList(), remembered)
                wanted.close()
                server.retry()

                assertEquals(failed.port, store.listening().port)
                assertEquals(listOf(failed.port), remembered)
            }
        }
    }

    @Test
    fun aListenerThatStartsSaysThePortAndTheReachItTries() = inspectors {
        ServerSocket(freePort()).use { taken ->
            val port = taken.localPort
            val (store, server) = new(port)
            server.start()
            store.listener { it is ListenerState.Failed }
            server.setReach(Reach.Network)
            store.listener { it is ListenerState.Failed && it.reach == Reach.Network }
            taken.close()

            server.retry()

            store.listening { it.reach == Reach.Network }
            assertEquals(
                listOf(ListenerState.Starting(port), ListenerState.Starting(port, Reach.Network)),
                reported.filterIsInstance<ListenerState.Starting>(),
            )
        }
    }

    @Test
    fun aRefusedPortCutsNoProbe() = inspectors {
        val (store, server) = new(freePort())
        server.start()
        FakeProbe(store.listening().port).use { probe ->
            val connection = probe.welcomed(session)
            ServerSocket(0).use { taken ->
                server.setPort(taken.localPort)
                store.listening { it.refused != null }

                // Still open: nothing arrives, and nothing ends.
                assertNull(withTimeoutOrNull(300.milliseconds) { connection.receive(); Unit })
                assertTrue(store.state.value.sessions.getValue(session.id).isConnected)
            }
        }
    }

    @Test
    fun theReachAndThePortItHasAskedAgainCutNoProbe() = inspectors {
        val (store, server) = new(freePort())
        server.start()
        server.setReach(Reach.Network)
        val listener = store.listening { it.reach == Reach.Network }
        FakeProbe(listener.port).use { probe ->
            val connection = probe.welcomed(session)

            server.setReach(Reach.Network)
            server.setPort(listener.port)

            // The same connection still: what the probe sends on it is acknowledged.
            connection.send(started(Uuid.random(), 0))
            assertEquals(TimeMachineServerMessage.Received(seq(0)), connection.receive())
            assertEquals(listener, store.state.value.listener)
        }
        // A port that was no change is not remembered with the next one.
        server.setReach(Reach.ThisComputer)
        store.listening { it.reach == Reach.ThisComputer }
        assertEquals(emptyList(), remembered)
    }

    @Test
    fun aRefusedChangeOfReachGoesBackEvenWhenAnotherProgramHasSinceSharedThePort() = inspectors {
        // macOS alone lets another program listen on every interface of a port bound on the loopback.
        assumeTrue("Tried on macOS only", System.getProperty("os.name").startsWith("Mac"))
        val (store, server) = new(freePort())
        server.start()
        val port = store.listening().port
        ServerSocket(port).use {
            server.setReach(Reach.Network)

            val listening = store.listening { it.refused != null }
            assertEquals(Reach.ThisComputer, listening.reach)
            assertEquals(Reach.Network, listening.refused?.reach)
            FakeProbe(port).use { probe -> probe.welcomed(session) }
        }
    }

    @Test
    fun aRefusedClosingLeavesTheListenerOpenToTheNetworkAndSaysSo() = inspectors {
        // Tried on macOS only: there, another program can take the IPv4 loopback of a port that is bound
        // on every interface.
        assumeTrue("Tried on macOS only", System.getProperty("os.name").startsWith("Mac"))
        val (store, server) = new(freePort())
        server.start()
        server.setReach(Reach.Network)
        val open = store.listening { it.reach == Reach.Network }
        ServerSocket(open.port, 50, InetAddress.getByName("127.0.0.1")).use {
            server.setReach(Reach.ThisComputer)

            // The one state the change ends in, whatever it is.
            val listening = assertIs<ListenerState.Listening>(store.listener { it != open })
            assertEquals(Reach.Network, listening.reach)
            assertEquals(Reach.ThisComputer, listening.refused?.reach)
            assertEquals(ListenerState.Failed.Reason.PortInUse, listening.refused?.reason)
            // The other program holds `127.0.0.1` alone: what answers at `::1` is the inspector, open again.
            if (hasIpv6()) assertTrue(answers("::1", open.port))
        }
    }

    @Test
    fun aPortNothingAnswersOnAndThatCannotBeBoundIsInUse() = inspectors {
        val loopback = if (hasIpv6()) "::1" else "127.0.0.1"
        Socket().use { holder ->
            holder.bind(InetSocketAddress(InetAddress.getByName(loopback), freePort()))
            val (store, server) = new(holder.localPort)

            server.start()

            val failed = assertIs<ListenerState.Failed>(store.listener())
            assertEquals(ListenerState.Failed.Reason.PortInUse, failed.reason)
            // The addresses that could be bound are let go.
            while (answers("127.0.0.1", holder.localPort)) delay(20.milliseconds)
        }
    }

    @Test
    fun twoChangesAskedAtOnceLeaveOneListener() = inspectors {
        val (store, server) = new(freePort())
        server.start()
        val port = store.listening().port
        val wanted = freePort()

        coroutineScope {
            launch(Dispatchers.Default) { server.setReach(Reach.Network) }
            launch(Dispatchers.Default) { server.setPort(wanted) }
        }

        store.listening { it.reach == Reach.Network && it.port == wanted }
        // Stopping the server stops the one engine there is: another one would go on answering.
        server.stop()
        while (answers("127.0.0.1", wanted) || answers("127.0.0.1", port)) delay(20.milliseconds)
    }

    private fun hasIpv6(): Boolean = try {
        ServerSocket().use { it.bind(InetSocketAddress(InetAddress.getByName("::1"), 0)) }
        true
    } catch (_: IOException) {
        false
    }
}
