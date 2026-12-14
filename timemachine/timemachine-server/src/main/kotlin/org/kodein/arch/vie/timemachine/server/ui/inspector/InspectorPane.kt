package org.kodein.arch.vie.timemachine.server.ui.inspector

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import org.kodein.arch.vie.VIE
import org.kodein.arch.vie.VIEViewModel
import org.kodein.arch.vie.VIEViewScope
import org.kodein.arch.vie.compose.VIEView

/**
 * A pane: the [key] its ViewModel lives under, and how to build it. A view remembers the pane it
 * composes (see [InspectorPane]): none is built in the body of a composition.
 *
 * @property scope The scope whose records the pane shows, which its ViewModel is released with once the
 *   store drops it; `null` for a pane of the window, which shows the store as a whole.
 */
internal class Pane<Model : VIE.Model, Intent : VIE.Intent, Signal : VIE.Signal>(
    val key: String,
    val scope: InspectorScope? = null,
    val newVM: () -> VIEViewModel<Model, Intent, Signal>,
) {
    /**
     * The key the pane's ViewModel is filed under, in the store [InspectorViewModels.owner] gives its [scope]. It mirrors `VIEView`,
     * which files a ViewModel under `<simple name of its class>:<key>`, and a pane types `newVM` as
     * `VIEViewModel<…>`. The [key] itself is also the pane's `PaneVisibility` id.
     */
    val storeKey: String get() = "${VIEViewModel::class.simpleName}:$key"
}

/**
 * The ViewModel of [pane] in this inspector's [Inspector.viewModels]: created if it is not there
 * yet, exactly as `VIEView` does, so a test can script it before anything is composed.
 */
internal fun <Model : VIE.Model, Intent : VIE.Intent, Signal : VIE.Signal> Inspector.viewModel(
    pane: Pane<Model, Intent, Signal>,
): VIEViewModel<Model, Intent, Signal> {
    val factory = viewModelFactory { initializer<VIEViewModel<Model, Intent, Signal>> { pane.newVM() } }
    @Suppress("UNCHECKED_CAST")
    return ViewModelProvider.create(viewModels.owner(pane.scope), factory)[pane.storeKey, VIEViewModel::class] as VIEViewModel<Model, Intent, Signal>
}

/**
 * A pane's view: [VIEView] under the pane's key, in the inspector's ViewModels of its scope, with the pane marked
 * shown for as long as it is composed. Every pane view goes through it, so none can forget either.
 *
 * The view that calls it remembers [pane], keyed by the inspector and by every argument of the
 * pane's factory, as in `remember(inspector, scope) { inspector.timelinePane(scope) }`: a pane
 * built in the body of a composition would be a new one at each recomposition, and so would the
 * lambda that builds its ViewModel.
 *
 * One call site shows a pane per scope, one at a time, and the view state below it belongs to the pane
 * shown: when another takes its place, what [content] remembers starts anew, so no list, no effect and
 * no model crosses from one ViewModel to another, and what it saves (a list's or a column's scroll) is
 * kept and given back when its pane is shown there again. The saved states are the call site's own,
 * because two call sites can show the same pane at once, as the rail and the drawer do.
 */
@Composable
internal inline fun <reified Model : VIE.Model, Intent : VIE.Intent, Signal : VIE.Signal> InspectorPane(
    pane: Pane<Model, Intent, Signal>,
    crossinline content: @Composable VIEViewScope<Intent, Signal>.(Model) -> Unit,
) {
    val inspector = LocalInspector.current
    DisposableEffect(inspector, pane.key) {
        inspector.visibility.show(pane.key)
        onDispose { inspector.visibility.hide(pane.key) }
    }
    rememberSaveableStateHolder().SaveableStateProvider(pane.key) {
        // The provider alone hands the nodes of the pane it replaces to the next one, which a lazy list
        // with a prefetch in flight does not survive: under a key of its own, the next pane's are new.
        key(pane.key) {
            // Asked for at each composition, never remembered: a store cleared under a pane that is still
            // composed is filed again, so the next state the store publishes releases it.
            CompositionLocalProvider(LocalViewModelStoreOwner provides inspector.viewModels.owner(pane.scope)) {
                VIEView(newVM = { pane.newVM() }, key = pane.key) { model -> content(model) }
            }
        }
    }
}
