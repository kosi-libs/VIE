package org.kodein.arch.vie.timemachine.client.connection

import io.ktor.client.HttpClient
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.pingInterval
import kotlin.time.Duration


/**
 * The HTTP client the probe connects to the inspector with.
 *
 * The connection is pinged every [pingInterval], and closed when a pong is late, so that a
 * half-open connection — a phone whose wifi dropped — is not streamed into for minutes. Browsers
 * expose no WebSocket pings: on the web, the probe relies on the browser to notice.
 * Ktor closes the session when a pong takes longer than twice the interval.
 */
internal fun inspectorHttpClient(pingInterval: Duration): HttpClient =
    HttpClient(timeMachineEngine) { install(WebSockets) { this.pingInterval = pingInterval } }
