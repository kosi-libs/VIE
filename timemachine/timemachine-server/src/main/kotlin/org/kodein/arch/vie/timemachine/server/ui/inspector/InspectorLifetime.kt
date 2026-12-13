package org.kodein.arch.vie.timemachine.server.ui.inspector

import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner

/**
 * The pane ViewModels of one store instance, filed by what they show. Those of the window, which show
 * the store as a whole, are in [viewModelStore] for as long as the inspector lives. Those of a scope
 * are in a store of that scope's own, which [retain] clears once the store no longer holds the scope:
 * a `ViewModelStore` cannot remove one key, so what goes together is filed together.
 *
 * It is the main thread's, as the composition that fills it is.
 */
internal class InspectorViewModels : ViewModelStoreOwner {

    override val viewModelStore: ViewModelStore = ViewModelStore()

    private val scoped = HashMap<InspectorScope, ViewModelStoreOwner>()

    /** Where the ViewModels of the panes of [scope] live; the window's own when it is `null`. */
    fun owner(scope: InspectorScope?): ViewModelStoreOwner =
        if (scope == null) this else scoped.getOrPut(scope) { ScopeViewModels() }

    /** Clears the ViewModels of every scope that is not [held] any more. */
    fun retain(held: (InspectorScope) -> Boolean) {
        val dropped = scoped.keys.filterNot(held)
        dropped.forEach { scoped.remove(it)?.viewModelStore?.clear() }
    }

    fun clear() {
        viewModelStore.clear()
        scoped.values.forEach { it.viewModelStore.clear() }
        scoped.clear()
    }

    private class ScopeViewModels : ViewModelStoreOwner {
        override val viewModelStore: ViewModelStore = ViewModelStore()
    }
}

/**
 * Releases, for as long as it is collected, the pane ViewModels of the scopes the store drops: a
 * cleared session, or the closed ViewModels cleared from a connected one. It runs on the main thread,
 * where the composition creates them.
 *
 * Each state is asked which scopes it still holds, rather than compared with the one before: a
 * ViewModel that a late composition creates for a scope already dropped goes with the next state.
 */
internal suspend fun Inspector.releaseDroppedScopes(): Nothing =
    store.state.collect { state -> viewModels.retain(state::holds) }
