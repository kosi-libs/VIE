package org.kodein.arch.vie.timemachine.server.transport

import java.util.prefs.AbstractPreferences
import java.util.prefs.BackingStoreException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue


/** The port kept from one run to the next, in preferences kept in memory. */
class PortPreferencesTest {

    @Test
    fun aPortIsKeptAndOneNoUserCanAskForIsNotRead() {
        val root = MemoryPreferences()
        val preferences = PortPreferences(root)
        assertNull(preferences.load())

        preferences.save(4000)
        assertEquals(4000, PortPreferences(root).load())

        preferences.save(80)
        assertNull(PortPreferences(root).load())
    }

    @Test
    fun readingAPortThatWasNeverSavedCreatesNothing() {
        val root = MemoryPreferences()

        assertNull(PortPreferences(root).load())

        assertFalse(root.nodeExists("org/kodein/arch/vie/timemachine"))
        assertEquals(emptyList(), root.childrenNames().toList())
    }

    @Test
    fun aSavedPortIsWrittenAtOnceUnderTheInspectorsNodeAndKey() {
        val root = MemoryPreferences()

        PortPreferences(root).save(4000)

        // Spelled out: a port saved by one run is looked for at the same place by the next.
        assertTrue(root.nodeExists("org/kodein/arch/vie/timemachine"))
        val node = root.node("org/kodein/arch/vie/timemachine") as MemoryPreferences
        assertEquals("4000", node.get("port", null))
        assertEquals(1, node.flushes)
        // The port was in what the flush wrote: a flush done before the port is put loses it when the window closes.
        assertEquals("4000", node.flushed["port"])
    }

    @Test
    fun preferencesThatFailCostNoMoreThanThePort() {
        assertNull(PortPreferences(MemoryPreferences(failing = true)).load())

        PortPreferences(MemoryPreferences(failing = true)).save(4000)
    }
}

/**
 * Preferences kept in memory, down from the root a test makes. Each node counts its flushes and keeps what
 * the last one wrote, and a [failing] tree is a store that can be neither listed nor written.
 */
private class MemoryPreferences(
    private val failing: Boolean = false,
    parent: MemoryPreferences? = null,
    name: String = "",
) : AbstractPreferences(parent, name) {

    private val values = mutableMapOf<String, String>()

    var flushes = 0
        private set

    /** What the node held the last time it was flushed. */
    var flushed: Map<String, String> = emptyMap()
        private set

    // Not left to the JDK, which asks for the user's own root to compare it with this one.
    override fun isUserNode() = true

    override fun putSpi(key: String, value: String) { values[key] = value }
    override fun getSpi(key: String): String? = values[key]
    override fun removeSpi(key: String) { values -= key }
    override fun removeNodeSpi() = Unit
    override fun keysSpi(): Array<String> = values.keys.toTypedArray()
    override fun childSpi(name: String): AbstractPreferences = MemoryPreferences(failing, this, name)
    override fun syncSpi() = Unit

    override fun childrenNamesSpi(): Array<String> =
        if (failing) throw BackingStoreException("The store cannot be listed") else emptyArray()

    override fun flushSpi() {
        if (failing) throw BackingStoreException("The store cannot be written")
        flushes++
        flushed = values.toMap()
    }
}
