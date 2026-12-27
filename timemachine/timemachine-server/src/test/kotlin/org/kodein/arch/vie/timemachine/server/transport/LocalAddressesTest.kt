package org.kodein.arch.vie.timemachine.server.transport

import java.net.InetAddress
import java.net.SocketException
import kotlin.test.Test
import kotlin.test.assertEquals


/** The addresses read on interfaces the test makes up: the system's cannot be made to fail. */
class LocalAddressesTest {

    @Test
    fun anInterfaceThatCannotBeReadIsLeftOutAndTheOthersAreKept() {
        val hosts = hostsAmong(sequenceOf("gone", "en0")) {
            if (it == "gone") throw SocketException("Device not configured")
            listOf(InetAddress.getByAddress(byteArrayOf(10, 0, 0, 2)))
        }

        assertEquals(listOf("10.0.0.2"), hosts)
    }
}
