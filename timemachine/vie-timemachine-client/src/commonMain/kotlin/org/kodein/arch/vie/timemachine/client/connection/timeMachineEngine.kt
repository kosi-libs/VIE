package org.kodein.arch.vie.timemachine.client.connection

import io.ktor.client.engine.HttpClientEngineFactory


/**
 * The ktor engine the probe connects to the inspector with: CIO on jvm, android and ios, Js on the web.
 * All are WebSocket-capable.
 *
 * The web is not on CIO although ktor's engine table lists it for JavaScript and WasmJs: there it only
 * runs under Node, which it opens its sockets with (`node:net`). In a browser every attempt fails with an
 * `UnsupportedOperationException`, and the probe never connects.
 *
 * Named explicitly rather than left to ktor's discovery, which picks the registered engine with the
 * highest priority — the host app's own, whenever it ships one. That engine may not support
 * WebSockets at all (`ktor-client-apache5`, `ktor-client-android`), and the probe would then never
 * connect.
 */
internal expect val timeMachineEngine: HttpClientEngineFactory<*>
