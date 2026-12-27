package org.kodein.arch.vie.timemachine.server.transport

import io.ktor.server.application.install
import io.ktor.server.application.serverConfig
import io.ktor.server.cio.CIO
import io.ktor.server.cio.CIOApplicationEngine
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.FrameTooBigException
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.kodein.arch.vie.timemachine.protocol.TimeMachineClientMessage
import org.kodein.arch.vie.timemachine.protocol.TimeMachineConnection
import org.kodein.arch.vie.timemachine.protocol.TimeMachineJson
import org.kodein.arch.vie.timemachine.protocol.TimeMachineSequence
import org.kodein.arch.vie.timemachine.server.core.TimeMachineEvent
import org.kodein.arch.vie.timemachine.server.model.ConnectionId
import org.kodein.arch.vie.timemachine.server.model.DefaultMaxChars
import org.kodein.arch.vie.timemachine.server.model.Limits
import org.kodein.arch.vie.timemachine.server.model.ListenerState
import org.kodein.arch.vie.timemachine.server.model.Reach
import org.kodein.arch.vie.timemachine.server.store.TimeMachineStore
import java.io.IOException
import java.net.BindException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds


/**
 * The inspector's WebSocket server: turns each probe connection's frames into [TimeMachineEvent]s
 * posted to [store], whose commands [connections] executes.
 *
 * Bound to the loopback addresses only, until [setReach] opens it to the network, so that a probe on a
 * device can reach it. Every connection is pinged every [pingPeriod], and closed when a pong takes longer
 * than [timeout], so that a half-open one is noticed.
 *
 * A change of reach or of port builds another engine, and closes every connection: a probe that can still
 * reach the listener connects again. A change that fails leaves the listener as it was, and says so in
 * [ListenerState.Listening.refused]. A change of port that fails closes nothing; a change of reach has to
 * stop the listener to try it, and to open it again as it was when the change is refused. When that fails
 * too, nothing listens: the state is a [ListenerState.Failed] on the previous reach and port, and what was
 * refused is not reported.
 *
 * A connection's first frame must be a text frame holding a [TimeMachineClientMessage.Hello], within
 * [handshakeTimeout]; otherwise the connection is closed with a reason saying what arrived instead,
 * and a first frame that does not decode is printed. Every later text frame that does not decode, or
 * is a further `Hello`, is printed and skipped; a later non-text frame is ignored. A skipped frame
 * whose JSON object still carries a numeric `sequence` is posted as a [TimeMachineEvent.Skipped], so
 * that its probe, acknowledged, does not wait on it.
 *
 * A frame larger than [maxFrameSize] bytes, first or later, closes the connection before it is read:
 * the probe is told it was too big, and the closing is printed. The default, [DefaultMaxChars], is
 * also the default of [org.kodein.arch.vie.timemachine.server.model.Limits.maxChars], which counts
 * characters where the cap counts UTF-8 bytes: a frame the cap lets through holds at most that many
 * characters, so it is never too heavy for a timeline with the default limits. The converse does not
 * hold: a frame of multi-byte characters can be refused though a timeline would keep it, such as
 * 12 Mi characters of three bytes each. Only the defaults are tied: the server does not know the
 * limits its store was given.
 *
 * @param port The port [start] listens on. 0 lets the system pick one, on the IPv4 loopback alone.
 * @param rememberPort Told the port asked of [setPort], once it is listened on.
 * @param pingPeriod How often each connection is pinged.
 * @param timeout How long a pong may take before its connection is closed. An application a debugger
 *   suspends whole, as IDEs do by default on a breakpoint, answers no ping: its connection is closed
 *   within [pingPeriod] + [timeout], and its session shows as disconnected while the developer looks
 *   at it. Nothing is lost: once resumed, the probe reconnects and sends again what was not
 *   acknowledged, which the session's sequences deduplicate. Each such pause leaves a reconnect
 *   divider, and an intervention asked during it ends `NotSent`, or `TimedOut` when asked before the
 *   connection was closed.
 */
class TimeMachineServer(
    private val store: TimeMachineStore,
    private val connections: TimeMachineConnections,
    port: Int = TimeMachineConnection.port,
    private val rememberPort: (Int) -> Unit = {},
    private val pingPeriod: Duration = 5.seconds,
    private val timeout: Duration = 10.seconds,
    private val handshakeTimeout: Duration = 10.seconds,
    private val maxFrameSize: Long = DefaultMaxChars,
) {

    private val nextId = AtomicLong()

    /** Held by each change of the listener, so that two cannot build two engines. */
    private val listening = Mutex()

    // What is listened on, or was last tried, and how that went: read and written under [listening], for the
    // store's state may not show it yet.
    private var port = port
    private var reach = Reach.ThisComputer
    private var failed = false

    /** Whether [port] was asked of [setPort] and has not been listened on yet. */
    private var unsaved = false

    /**
     * The engine's own coroutines fail on their own, besides [start] throwing: a failed bind is one. Left
     * alone, that reaches the thread's uncaught handler, which `runTest` reports against the next test of
     * the same JVM. [start] reports the failure, so it is only printed here.
     */
    private val engineFailures = CoroutineExceptionHandler { _, e ->
        println("TimeMachine: the server's engine failed")
        e.printStackTrace()
    }

    /**
     * The engine that listens, or the one that is starting. A start that fails puts back the one before it,
     * which may have been stopped to make room, or `null`.
     */
    @Volatile
    private var server: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null

    private fun engine(reach: Reach, port: Int) = embeddedServer(
        CIO,
        serverConfig {
            parentCoroutineContext = engineFailures
            module {
                install(WebSockets) {
                    pingPeriod = this@TimeMachineServer.pingPeriod
                    timeout = this@TimeMachineServer.timeout
                    maxFrameSize = this@TimeMachineServer.maxFrameSize
                }
                routing {
                    webSocket(TimeMachineConnection.path) { serve(ConnectionId(nextId.getAndIncrement())) }
                }
            }
        },
    ) {
        val listenPort = port
        for (address in hosts(reach, listenPort)) {
            connector {
                host = address
                this.port = listenPort
            }
        }
    }

    /**
     * The addresses a listener of [reach] binds. A probe's `localhost` may resolve to either loopback, so
     * both are bound where the computer has both; the system would pick a port for each when asked for 0.
     * The one address of [Reach.Network] takes both families: asked for `0.0.0.0`, the JDK opens a socket
     * that also accepts IPv6 connections, where the computer has IPv6.
     */
    private fun hosts(reach: Reach, port: Int): List<String> = when (reach) {
        Reach.Network -> listOf("0.0.0.0")
        Reach.ThisComputer -> if (port != 0 && hasIpv6Loopback()) listOf("127.0.0.1", "::1") else listOf("127.0.0.1")
    }

    /**
     * Starts listening: reports [ListenerState.Starting] with what it tries, then the outcome, to [store],
     * each as a [TimeMachineEvent.ListenerChanged]. Never throws, except the cancellation of the calling
     * coroutine, which reports no outcome.
     */
    suspend fun start() {
        listening.withLock {
            store.post(TimeMachineEvent.ListenerChanged(ListenerState.Starting(port, reach)))
            report(open(reach, port))
        }
    }

    /**
     * Listens again after a failure: reports [ListenerState.Starting], then the outcome, as [start] does.
     *
     * Does nothing unless the listener has failed, so a listening server's connections are never
     * cut off.
     */
    suspend fun retry() {
        listening.withLock {
            if (!failed) return
            store.post(TimeMachineEvent.ListenerChanged(ListenerState.Starting(port, reach)))
            report(open(reach, port))
        }
    }

    /** Listens for [reach] instead, on the same port. Does nothing when it already does. */
    suspend fun setReach(reach: Reach) {
        listening.withLock { move(reach, port) }
    }

    /** Listens on [port] instead, with the same reach. Does nothing when it already does. */
    suspend fun setPort(port: Int) {
        listening.withLock {
            if (port == this.port && !failed) return
            unsaved = true
            move(reach, port)
        }
    }

    /**
     * Listens on [toReach] and [toPort] with another engine. When that fails, listens as before and reports
     * what was refused; when nothing was listening, reports the failure. That holds both ways: a listener
     * that cannot be closed to the network is opened to it again, and says so.
     *
     * Another port is opened before the engine is stopped, the two not being in each other's way. The same
     * port has to be left first, and taken again when the change fails. When it cannot be taken again,
     * nothing listens: what is reported is that failure, on the previous reach and port, and what was
     * refused is dropped.
     */
    private suspend fun move(toReach: Reach, toPort: Int) {
        if (!failed && toReach == reach && toPort == port) return
        val previous = server
        val wasListening = !failed && previous != null
        val samePort = toPort == port
        if (wasListening && samePort) previous.stopSuspend(0, StopTimeoutMillis)
        var outcome = if (wasListening && samePort) openReleased(toReach, toPort) else open(toReach, toPort)
        if (wasListening && outcome is ListenerState.Failed) {
            unsaved = false
            val refused = ListenerState.Refused(toPort, toReach, outcome.reason, outcome.message)
            val back = if (samePort) {
                // Without asking who answers on the port: the inspector was listening there, whoever came to
                // share it since, and binding tells whether it still can.
                openReleased(reach, port, askFirst = false)
            } else {
                ListenerState.Listening(port, reach)
            }
            outcome = if (back is ListenerState.Listening) back.copy(refused = refused) else back
        } else {
            if (wasListening && !samePort) previous.stopSuspend(0, StopTimeoutMillis)
            reach = toReach
            port = toPort
        }
        report(outcome)
    }

    /** As [open], on a port the engine just stopped may not have left yet: tried again for a moment while it is in use. */
    private suspend fun openReleased(reach: Reach, port: Int, askFirst: Boolean = true): ListenerState {
        repeat(RebindAttempts - 1) {
            val outcome = open(reach, port, askFirst)
            if (outcome !is ListenerState.Failed || outcome.reason != ListenerState.Failed.Reason.PortInUse) return outcome
            delay(RebindDelay)
        }
        return open(reach, port, askFirst)
    }

    /**
     * Listens on [reach] and [port] with a new engine, since one cannot start twice: the state that ends
     * in, [ListenerState.Listening] or [ListenerState.Failed]. A failed engine holds nothing.
     *
     * @param askFirst Whether a port something already answers on is left alone: see [isAnswering].
     */
    private suspend fun open(reach: Reach, port: Int, askFirst: Boolean = true): ListenerState {
        if (askFirst && port != 0 && withContext(Dispatchers.IO) { isAnswering(port, reach) }) {
            return ListenerState.Failed(ListenerState.Failed.Reason.PortInUse, "Another program answers on port $port", port, reach)
        }
        val before = server
        val engine = engine(reach, port)
        server = engine
        try {
            engine.startSuspend(wait = false)
        } catch (e: Exception) {
            // Some of its addresses may be bound, when another one could not be.
            engine.stop(0, 0)
            // What still listens, when this was another port, stays what [stop] stops.
            server = before
            // A cancellation is reported only when it is not this coroutine's: CIO may throw the bind
            // failure wrapped in one.
            currentCoroutineContext().ensureActive()
            return listenerFailure(e).copy(port = port, reach = reach)
        }
        // Already complete once start returns; it would never complete after a failure.
        return ListenerState.Listening(engine.engine.resolvedConnectors().first().port, reach)
    }

    private fun report(outcome: ListenerState) {
        failed = outcome is ListenerState.Failed
        if (outcome is ListenerState.Listening) {
            // A port asked as 0 is the system's choice: kept, so that a change of reach stays on it.
            port = outcome.port
            if (unsaved) {
                unsaved = false
                rememberPort(outcome.port)
            }
        }
        store.post(TimeMachineEvent.ListenerChanged(outcome))
    }

    fun stop() {
        server?.stop(0, 0)
    }

    private suspend fun DefaultWebSocketServerSession.serve(id: ConnectionId) {
        connections.register(id, this)
        try {
            val hello = handshake(id) ?: return
            store.post(TimeMachineEvent.HelloReceived(id, hello, Clock.System.now()))
            for (frame in incoming) {
                if (frame !is Frame.Text) continue
                val text = frame.readText()
                when (val message = decode(text)) {
                    null -> {
                        val sequence = sequenceIn(text)
                        val acknowledged = if (sequence == null) "" else " at sequence ${sequence.value}, acknowledged"
                        println("TimeMachine: skipped an undecodable ${text.length}-character frame on connection ${id.value}$acknowledged: ${text.excerpt()}")
                        sequence?.let { store.post(TimeMachineEvent.Skipped(id, it)) }
                    }
                    is TimeMachineClientMessage.Hello -> println("TimeMachine: skipped a further hello on connection ${id.value}")
                    else -> store.post(TimeMachineEvent.MessageReceived(id, message, text.length, Clock.System.now()))
                }
            }
        } catch (e: FrameTooBigException) {
            // Ktor already closed the connection, telling the probe why.
            println("TimeMachine: closed connection ${id.value} on a ${e.frameSize}-byte frame, over the $maxFrameSize-byte cap")
        } catch (e: java.io.IOException) {
            // Ktor already sends the close, but a half-open peer never answers it, and `joinSession` would
            // wait for it forever: cancelling is what frees the socket.
            println("TimeMachine: lost connection ${id.value}: ${e.message}")
            cancel()
        } finally {
            store.post(TimeMachineEvent.Disconnected(id, Clock.System.now()))
            connections.unregister(id)
        }
    }

    /**
     * The connection's first frame, when it is a hello. Otherwise `null`, and the connection is
     * closed with a reason saying what arrived instead, unless the probe already left. A probe that
     * does not answer that close in time has its connection cancelled, as [TimeMachineConnections.close]
     * does.
     *
     * @throws FrameTooBigException when the first frame is over [maxFrameSize].
     */
    private suspend fun DefaultWebSocketServerSession.handshake(id: ConnectionId): TimeMachineClientMessage.Hello? {
        // A closed channel is a probe that left: there is no one to tell. A frame over the cap closes it
        // too, and is reported as a later one would be.
        val frame = withTimeoutOrNull(handshakeTimeout) { incoming.receiveCatching() }?.let { result ->
            (result.exceptionOrNull() as? FrameTooBigException)?.let { throw it }
            result.getOrNull() ?: return null
        }
        val reason = when (frame) {
            null -> "Expected a hello within $handshakeTimeout"
            !is Frame.Text -> "Expected a hello, got a ${frame.frameType.name.lowercase()} frame"
            else -> {
                val text = frame.readText()
                when (val message = decode(text)) {
                    is TimeMachineClientMessage.Hello -> return message
                    null -> {
                        println("TimeMachine: closed connection ${id.value} on an undecodable ${text.length}-character first frame: ${text.excerpt()}")
                        "Expected a hello, got an undecodable frame"
                    }
                    else -> "Expected a hello, got a ${message::class.simpleName}"
                }
            }
        }
        connections.close(this, CloseReason(CloseReason.Codes.VIOLATED_POLICY, reason))
        return null
    }

    private fun decode(text: String): TimeMachineClientMessage? =
        try {
            TimeMachineJson.decodeFromString(TimeMachineClientMessage.serializer(), text)
        } catch (_: Exception) {
            null
        }

    /** The start of a frame: an observation carries a whole object, of any size. */
    private fun String.excerpt(): String = if (length <= 100) this else "${take(100)}…"
}

/** How long a stopped engine is given to close its connections. */
private const val StopTimeoutMillis = 2_000L

private val RebindDelay = 100.milliseconds

/** How many times a port just left is tried, [RebindDelay] apart. */
private const val RebindAttempts = 10

/** How long a connection to a port of this computer is given: a listener accepts at once. */
private const val AnswerTimeoutMillis = 200

/**
 * Whether something already answers on [port] of this computer, at the addresses a listener of [reach]
 * would be found at. A bind does not always tell: macOS lets one program listen on one address of the
 * computer and another on every interface, on the same port, and says nothing to either.
 *
 * Asked before a bind, never after it: it tells a second inspector apart when the listener opens, and
 * watches nothing once it listens. A program that comes to share the port of a listener open to the
 * network, as macOS lets one do on the loopback addresses, is not seen.
 */
private fun isAnswering(port: Int, reach: Reach): Boolean {
    val addresses = listOf("127.0.0.1", "::1") + if (reach == Reach.Network) localAddresses() else emptyList()
    return addresses.any { address ->
        try {
            Socket().use { it.connect(InetSocketAddress(InetAddress.getByName(address), port), AnswerTimeoutMillis) }
            true
        } catch (_: IOException) {
            false
        }
    }
}

private fun hasIpv6Loopback(): Boolean = try {
    ServerSocket().use { it.bind(InetSocketAddress(InetAddress.getByName("::1"), 0)) }
    true
} catch (_: IOException) {
    false
}

/**
 * The `sequence` of a frame that does not decode, read leniently: `null` unless it is a JSON
 * object holding a whole number there.
 */
internal fun sequenceIn(text: String): TimeMachineSequence? =
    try {
        ((TimeMachineJson.parseToJsonElement(text) as? JsonObject)?.get("sequence") as? JsonPrimitive)
            ?.takeUnless { it.isString }?.longOrNull?.let(::TimeMachineSequence)
    } catch (_: Exception) {
        null
    }

/**
 * What the listener's state says of [thrown], which starting it ended with: the message of its root
 * cause, and a port in use when that cause is a [BindException].
 *
 * The type tells, not the message, which the system words in its own language. A bind also fails on
 * an address that is not the machine's and on a port the process may not take: listening on the
 * loopbacks it has, or on every interface, on an unprivileged port, leaves the port in use.
 */
internal fun listenerFailure(thrown: Throwable): ListenerState.Failed {
    val cause = generateSequence(thrown) { it.cause }.last()
    return ListenerState.Failed(
        reason = if (cause is BindException) ListenerState.Failed.Reason.PortInUse else ListenerState.Failed.Reason.Other,
        message = cause.message ?: cause.toString(),
    )
}
