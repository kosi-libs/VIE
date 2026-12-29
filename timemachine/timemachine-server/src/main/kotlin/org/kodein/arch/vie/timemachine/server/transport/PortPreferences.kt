package org.kodein.arch.vie.timemachine.server.transport

import org.kodein.arch.vie.timemachine.server.model.UserPorts
import java.util.prefs.Preferences


/**
 * Where the inspector keeps the port it was last asked to listen on: the user's preferences, as the system
 * stores them for Java (the registry on Windows). Nothing else is kept there, and the inspector's own node
 * is not created until a port is saved.
 *
 * Neither [load] nor [save] throws: preferences that cannot be read or written cost a port to type again.
 */
internal class PortPreferences(private val root: Preferences? = null) {

    /** The port last saved, or `null` when there is none the inspector may listen on. */
    fun load(): Int? = try {
        // Asked for in here, not at construction: preferences the system fails to give cost no more than the port.
        val preferences = root ?: Preferences.userRoot()
        // Asked first: `node` creates what it does not find.
        if (!preferences.nodeExists(Path)) null
        else preferences.node(Path).getInt(Key, 0).takeIf { it in UserPorts }
    } catch (e: Exception) {
        println("TimeMachine: could not read the saved port: $e")
        null
    }

    fun save(port: Int) {
        try {
            val node = (root ?: Preferences.userRoot()).node(Path)
            node.putInt(Key, port)
            // Now, not at exit: the window's `application` ends the process.
            node.flush()
        } catch (e: Exception) {
            println("TimeMachine: could not save port $port: $e")
        }
    }

    private companion object {
        const val Path = "org/kodein/arch/vie/timemachine"
        const val Key = "port"
    }
}
