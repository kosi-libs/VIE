package org.kodein.arch.vie.timemachine.server.transport

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketException
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn


/** How often the addresses are read again. */
private val ReadPeriod = 3.seconds

/** [localAddresses], now and each time they change: a computer changes network without telling. */
internal fun localAddressChanges(): Flow<List<String>> = flow {
    while (true) {
        emit(localAddresses())
        delay(ReadPeriod)
    }
}.distinctUntilChanged().flowOn(Dispatchers.IO)

/**
 * The IPv4 addresses another device may reach this computer at, those of a private network first: what a
 * probe is given as its `host`. Empty when the computer has none, or when the system does not list its
 * interfaces.
 */
internal fun localAddresses(): List<String> = try {
    hostsAmong(NetworkInterface.getNetworkInterfaces().asSequence()) {
        // Read in here, so that an interface that throws is left out alone.
        // Tunnels and bridges included: a device behind one is given its address.
        if (it.isUp && !it.isLoopback) it.inetAddresses.toList() else emptyList()
    }
} catch (e: Exception) {
    println("TimeMachine: could not list the network addresses: $e")
    emptyList()
}

/**
 * The IPv4 addresses [read] finds on [interfaces], those of a private network first. An interface the
 * system fails to describe, as one that goes away while it is read, is left out: the others still count.
 */
internal fun <I> hostsAmong(interfaces: Sequence<I>, read: (I) -> List<InetAddress>): List<String> =
    interfaces.flatMap { try { read(it) } catch (_: SocketException) { emptyList() } }
        .filterIsInstance<Inet4Address>()
        .filterNot { it.isLinkLocalAddress }
        .sortedBy { !it.isSiteLocalAddress }
        .mapNotNull { it.hostAddress }
        .toList()
