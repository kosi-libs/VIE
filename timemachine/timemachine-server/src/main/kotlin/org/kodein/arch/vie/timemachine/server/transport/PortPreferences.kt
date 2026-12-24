package org.kodein.arch.vie.timemachine.server.transport

import org.kodein.arch.vie.timemachine.server.model.UserPorts
import java.util.prefs.Preferences


/**
 * Where the inspector keeps the port it was last asked to listen on: the user's preferences, as the system
 * stores them for Java (the registry on Windows). Nothing else is kept there.
 *
 * Neither [load] nor [save] throws: preferences that cannot be read or written cost a port to type again.
 */
internal class PortPreferences(
    private val node: () -> Preferences = { Preferences.userRoot().node("org/kodein/arch/vie/timemachine") },
) {

    /** The port last saved, or `null` when there is none the inspector may listen on. */
    fun load(): Int? = try {
        node().getInt(Key, 0).takeIf { it in UserPorts }
    } catch (e: Exception) {
        println("TimeMachine: could not read the saved port: $e")
        null
    }

    fun save(port: Int) {
        try {
            val node = node()
            node.putInt(Key, port)
            // Now, not at exit: the window's `application` ends the process.
            node.flush()
        } catch (e: Exception) {
            println("TimeMachine: could not save port $port: $e")
        }
    }

    private companion object {
        const val Key = "port"
    }
}
