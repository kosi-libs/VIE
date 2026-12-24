package org.kodein.arch.vie.timemachine.server.transport

import java.net.Inet4Address
import java.net.NetworkInterface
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
 * probe is given as its `host`. Empty when the computer has none, or when the system does not say.
 */
internal fun localAddresses(): List<String> = try {
    NetworkInterface.getNetworkInterfaces().asSequence()
        .filter { it.isUp && !it.isLoopback && !it.isVirtual }
        .flatMap { it.inetAddresses.asSequence() }
        .filterIsInstance<Inet4Address>()
        .filterNot { it.isLinkLocalAddress }
        .sortedBy { !it.isSiteLocalAddress }
        .mapNotNull { it.hostAddress }
        .toList()
} catch (e: Exception) {
    println("TimeMachine: could not list the network addresses: $e")
    emptyList()
}
