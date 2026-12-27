package org.kodein.arch.vie.timemachine.server.transport

import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import org.junit.AssumptionViolatedException


/** Whether something accepts a connection at [address] on [port]. */
internal fun answers(address: String, port: Int): Boolean = try {
    Socket().use { it.connect(InetSocketAddress(InetAddress.getByName(address), port), 500) }
    true
} catch (_: IOException) {
    false
}

/**
 * A port nothing answers on at either loopback address, for an inspector to listen on.
 * It fails once something answered on each of the [FreePortAttempts] ports it was handed.
 *
 * The system is asked for it at `127.0.0.1`. Asked for a port of every address, or of `::1`, macOS
 * hands out one another program listens on at `127.0.0.1` only, which the inspector leaves alone
 * since something answers there. Asked at `127.0.0.1`, it still hands out one another program
 * listens on at `::1` only: hence the question to both addresses.
 */
internal fun freePort(): Int {
    repeat(FreePortAttempts) {
        val port = ServerSocket().use {
            it.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0))
            it.localPort
        }
        if (!answers("127.0.0.1", port) && !answers("::1", port)) return port
    }
    error("Something answers on each of the $FreePortAttempts ports the system handed out")
}

/**
 * An IPv4 address of this computer other than the loopback's, read from the system and not from the
 * inspector's own list: where a test asks whether the listener answers. The test that asks is skipped
 * where there is none.
 */
internal fun networkAddress(): String =
    NetworkInterface.getNetworkInterfaces().asSequence()
        .filter { it.isUp && !it.isLoopback }
        .flatMap { it.inetAddresses.asSequence() }
        .filterIsInstance<Inet4Address>()
        .firstOrNull { !it.isLinkLocalAddress }?.hostAddress
        ?: throw AssumptionViolatedException("This computer has no network address")

/** How many ports [freePort] asks the system for before it gives up. */
private const val FreePortAttempts = 100
