package org.kodein.arch.vie.timemachine.server.ui.inspector

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * The keys of the panes that are composed, counted: the compact drawer and the rail can compose the
 * same pane, so a key shown twice and hidden once is still shown.
 */
internal class PaneVisibility {

    private val counts = MutableStateFlow<Map<String, Int>>(emptyMap())

    fun show(key: String) {
        counts.update { it + (key to (it[key] ?: 0) + 1) }
    }

    fun hide(key: String) {
        counts.update { val left = (it[key] ?: 0) - 1; if (left > 0) it + (key to left) else it - key }
    }

    fun shown(key: String): Flow<Boolean> = counts.map { it.shows(key) }.distinctUntilChanged()

    /** Whether [key] is shown now: what [shown] holds, read at once. */
    fun isShown(key: String): Boolean = counts.value.shows(key)

    private fun Map<String, Int>.shows(key: String): Boolean = (this[key] ?: 0) > 0
}
