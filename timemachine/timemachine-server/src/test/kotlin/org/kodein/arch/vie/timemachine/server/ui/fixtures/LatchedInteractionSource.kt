package org.kodein.arch.vie.timemachine.server.ui.fixtures

import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow


/**
 * An interaction source that hands its last interaction to a collector that starts after it, as well as
 * to those already collecting: an indication shows what was emitted however late it is attached.
 */
internal class LatchedInteractionSource : MutableInteractionSource {
    override val interactions: MutableSharedFlow<Interaction> = MutableSharedFlow(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override suspend fun emit(interaction: Interaction) = interactions.emit(interaction)
    override fun tryEmit(interaction: Interaction): Boolean = interactions.tryEmit(interaction)
}
