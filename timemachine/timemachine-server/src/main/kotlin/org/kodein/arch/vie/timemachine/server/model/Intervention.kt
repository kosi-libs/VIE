package org.kodein.arch.vie.timemachine.server.model

import org.kodein.arch.vie.timemachine.protocol.TimeMachineInterventionResult
import org.kodein.arch.vie.timemachine.protocol.TimeMachineSequence
import org.kodein.arch.vie.timemachine.protocol.TimeMachineServerMessage
import org.kodein.arch.vie.timemachine.protocol.VIEObjectKind
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.json.JsonElement


/**
 * An intervention the inspector asked for, and the facts recorded about it since.
 *
 * The probe answers with its result right away and never again, while the observation it tags goes
 * through the probe's queue: they arrive in either order, and either can arrive without the other.
 * So [status] is a function of the facts, not of the order they arrived in.
 *
 * @property sent Whether the [TimeMachineServerMessage.Intervene] was handed to the transport, the
 *   session having a connection the store believed alive when it applied the request: not when the
 *   session was disconnected. An attempt, not a delivery: a connection that turns out to be gone,
 *   ended in the same batch or before the frame is written, drops it unnoticed, and the intervention
 *   ends [InterventionStatus.TimedOut] rather than [InterventionStatus.NotSent].
 * @property result The probe's first answer.
 * @property taggedSequence The sequence of the observation tagged with [requestId], whether it was
 *   placed or counted as evicted.
 * @property deadlinePassedAt When its deadline passed.
 */
data class Intervention(
    val requestId: Uuid,
    val kind: VIEObjectKind,
    val typeName: String,
    val asJson: JsonElement,
    val requestedAt: Instant,
    val sent: Boolean,
    val result: TimeMachineInterventionResult? = null,
    val taggedSequence: TimeMachineSequence? = null,
    val deadlinePassedAt: Instant? = null,
) {

    /** What the facts say, a tagged row outranking everything once the request was sent. */
    val status: InterventionStatus
        get() = when {
            !sent -> InterventionStatus.NotSent
            taggedSequence != null -> InterventionStatus.Succeeded(taggedSequence)
            result is TimeMachineInterventionResult.Failure -> InterventionStatus.Failed(result)
            deadlinePassedAt == null -> InterventionStatus.Pending
            result is TimeMachineInterventionResult.Success -> InterventionStatus.AcceptedNotObserved
            else -> InterventionStatus.TimedOut
        }
}
