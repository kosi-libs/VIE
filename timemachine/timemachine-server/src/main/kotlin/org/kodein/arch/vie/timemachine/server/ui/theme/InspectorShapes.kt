package org.kodein.arch.vie.timemachine.server.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * The theme's corner radii, by slot of Material's shape scale.
 *
 * - `extraSmall`, 4 dp: read by Material's menus (the composer's type menu), by a highlighted JSON tree line and by a text link's hover.
 * - `small`, 6 dp: read by the composer's type field and the toggle chips.
 * - `medium`, 8 dp: read by the session rows, the ViewModel rows and the callouts.
 * - `large` and `extraLarge`, 12 dp: read by nothing.
 *
 * The views write their other radii by hand, mostly at these values: the search field and the composer's
 * result message at 6, the changes card, the listener's message and the JSON editor at 8, the type info popover at 12.
 * Some have no slot: the rail's tiles and the probe snippet's card at 10.
 * Buttons and pills are [InspectorPillShape]. Chips and badges are [InspectorChipShape]: 4 dp like
 * `extraSmall`, but their own, so that a menu's corners can change with no chip following.
 */
val InspectorShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

/** Buttons and pills are fully rounded. */
val InspectorPillShape = CircleShape

/** Chips and badges: an id, a status, a kind, a type. */
val InspectorChipShape = RoundedCornerShape(4.dp)
