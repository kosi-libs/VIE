package org.kodein.arch.vie.timemachine.server.transport

import java.util.prefs.Preferences
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid


/** The port kept from one run to the next, in a node of the system's preferences made for the test. */
class PortPreferencesTest {

    @Test
    fun aPortIsKeptAndOneNoUserCanAskForIsNotRead() {
        val name = "org/kodein/arch/vie/timemachine-test-${Uuid.random()}"
        val node = { Preferences.userRoot().node(name) }
        try {
            val preferences = PortPreferences(node)
            assertNull(preferences.load())

            preferences.save(4000)
            assertEquals(4000, PortPreferences(node).load())

            preferences.save(80)
            assertNull(PortPreferences(node).load())
        } finally {
            node().removeNode()
        }
    }
}
