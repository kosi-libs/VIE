package org.kodein.arch.vie.timemachine.client.connection

import io.ktor.client.plugins.websocket.webSocket
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlinx.coroutines.test.runTest
import org.kodein.arch.vie.timemachine.client.ProbeTuning
import org.kodein.arch.vie.timemachine.protocol.TimeMachineConnection


class InspectorHttpClientTest {

    // A port nothing listens on, and that a browser does not refuse as unsafe.
    private val closedPort = 47123

    /**
     * A browser can open a socket with the probe's client: a closed port fails the way a refused connection does.
     *
     * CIO, on js and wasmJs, opens its sockets with Node's `node:net`: in a browser it fails with an
     * `UnsupportedOperationException` instead, on every attempt, and the probe never connects.
     */
    @Test
    fun refusedConnectionIsAConnectionFailureInABrowser() = runTest {
        val failure = runCatching {
            inspectorHttpClient(ProbeTuning.Connection().pingInterval).use { client ->
                client.webSocket(host = "localhost", port = closedPort, path = TimeMachineConnection.path) {}
            }
        }.exceptionOrNull()

        assertNotNull(failure, "nothing listens on port $closedPort, the connection must fail")
        assertFalse(failure is UnsupportedOperationException, "the engine cannot open a socket in a browser: $failure")
    }
}
