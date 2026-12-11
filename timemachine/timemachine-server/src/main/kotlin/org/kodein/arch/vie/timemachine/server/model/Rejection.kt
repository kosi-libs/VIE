package org.kodein.arch.vie.timemachine.server.model

import kotlin.time.Instant
import kotlin.uuid.Uuid


/**
 * The probe of session [sessionId] speaks a protocol this inspector does not: one record however
 * often it retries.
 *
 * @property protocolVersion The probe's protocol version.
 * @property dismissed Whether it was dismissed. A dismissal holds for [sessionId], whatever the
 *   later attempts.
 */
data class Rejection(
    val sessionId: Uuid,
    val name: String,
    val protocolVersion: Int,
    val attempts: Int,
    val lastAttemptAt: Instant,
    val dismissed: Boolean = false,
)
