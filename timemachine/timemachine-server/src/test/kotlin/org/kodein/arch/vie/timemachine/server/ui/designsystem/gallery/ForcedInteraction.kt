package org.kodein.arch.vie.timemachine.server.ui.designsystem.gallery

import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import org.kodein.arch.vie.timemachine.server.ui.fixtures.LatchedInteractionSource


/**
 * What a specimen in [state] reports as its interactions: the pointer over it when hovered, pressed on it
 * when pressed, nothing otherwise. Given to the specimen's `interactionSource`, it makes a still render
 * show that state.
 */
@Composable
internal fun rememberSpecimenInteraction(state: SpecimenState): MutableInteractionSource = remember(state) {
    LatchedInteractionSource().apply {
        when (state) {
            SpecimenState.Enabled, SpecimenState.Disabled -> Unit
            SpecimenState.Hovered -> tryEmit(HoverInteraction.Enter())
            SpecimenState.Pressed -> tryEmit(PressInteraction.Press(Offset.Zero))
        }
    }
}
