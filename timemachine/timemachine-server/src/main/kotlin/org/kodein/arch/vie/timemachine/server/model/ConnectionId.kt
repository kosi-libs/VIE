package org.kodein.arch.vie.timemachine.server.model

/**
 * Identifies one WebSocket connection. Opaque to the store: the transport assigns it, and it never
 * outlives the transport's process.
 */
@JvmInline
value class ConnectionId(val value: Long)
