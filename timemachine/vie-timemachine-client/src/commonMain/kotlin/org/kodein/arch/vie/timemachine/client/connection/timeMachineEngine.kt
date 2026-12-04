package org.kodein.arch.vie.timemachine.client.connection

import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.engine.cio.CIO


/**
 * The ktor engine the probe connects to the inspector with: CIO, on every platform.
 *
 * Named explicitly rather than left to ktor's discovery, which picks the registered engine with the
 * highest priority — the host app's own, whenever it ships one. That engine may not support
 * WebSockets at all (`ktor-client-apache5`, `ktor-client-android`), and the probe would then never
 * connect.
 */
internal val timeMachineEngine: HttpClientEngineFactory<*> get() = CIO
