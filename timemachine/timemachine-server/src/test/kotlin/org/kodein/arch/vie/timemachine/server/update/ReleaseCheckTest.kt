package org.kodein.arch.vie.timemachine.server.update

import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.kodein.arch.vie.timemachine.server.model.Release
import org.kodein.arch.vie.timemachine.server.store.TimeMachineStore


private const val Notes = "https://github.com/kosi-libs/VIE/releases/tag/v0.4.0"

/** [vie] is the JSON of the field, quotes included. */
private fun manifest(version: String, notes: String = Notes, vie: String = "\"0.4.0\"") =
    """{"version":"$version","vie":$vie,"dmg":"https://github.com/x.dmg","size":1,"sha256":"00","notes":"$notes","windows":{}}"""

/** Where the latest release is asked for, played by a server of this computer. */
class ReleaseCheckTest {

    private val asked = CopyOnWriteArrayList<String>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply { start() }

    @AfterTest
    fun stop() = server.stop(0)

    /** The address of [path], which answers [status] and [body], or sends to [location]. */
    private fun answering(body: String = "", status: Int = 200, path: String = "/latest.json", location: String? = null): String {
        server.createContext(path) { exchange ->
            asked += exchange.requestHeaders.getFirst("User-Agent")
            location?.let { exchange.responseHeaders.add("Location", it) }
            val bytes = body.toByteArray()
            exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        return "http://127.0.0.1:${server.address.port}$path"
    }

    private fun newer(address: String, current: String = "1.3.0"): Release? =
        runBlocking { newerRelease(current, address, timeout = 2.seconds) }

    @Test
    fun aLaterVersionIsToldWithItsVieVersionAndItsPage() {
        assertEquals(Release("0.4.0", Notes), newer(answering(manifest("1.4.0"))))
        assertEquals(listOf("VIE-TimeMachine/1.3.0"), asked)
    }

    @Test
    fun theRedirectsOfTheLatestReleaseAreFollowed() {
        val file = answering(manifest("1.4.0"), path = "/asset")

        assertEquals(Release("0.4.0", Notes), newer(answering(status = 302, location = file)))
    }

    @Test
    fun theSameVersionOrAnEarlierOneIsNothingNew() {
        assertNull(newer(answering(manifest("1.3.0"), path = "/same")))
        assertNull(newer(answering(manifest("1.2.9"), path = "/earlier")))
    }

    @Test
    fun versionsCompareAsNumbers() {
        assertEquals(Release("0.4.0", Notes), newer(answering(manifest("1.10.0")), current = "1.9.0"))
    }

    @Test
    fun whatCannotBeReadIsNothingNew() {
        // A release with no installers yet has no manifest.
        assertNull(newer(answering(status = 404, path = "/missing")))
        assertNull(newer(answering("<html>", path = "/page")))
        assertNull(newer(answering("""{"version":"1.4.0"}""", path = "/partial")))
        assertNull(newer(answering(manifest("latest"), path = "/word")))
        assertNull(newer("not an address"))
        val closed = ServerSocket(0).use { it.localPort }
        assertNull(newer("http://127.0.0.1:$closed/latest.json"))
    }

    @Test
    fun aVersionThatCannotBeReadIsPrinted() {
        val out = System.out
        val printed = ByteArrayOutputStream()
        System.setOut(PrintStream(printed, true))
        try {
            assertNull(newer(answering(manifest("v1.4.0"))))
        } finally {
            System.setOut(out)
        }

        assertTrue("v1.4.0 is not a version X.Y.Z" in printed.toString(), printed.toString())
    }

    @Test
    fun whatIsNotAVieVersionIsNotShown() {
        assertNull(newer(answering(manifest("1.4.0", vie = "null"), path = "/none")))
        assertNull(newer(answering(manifest("1.4.0", vie = "4"), path = "/number")))
        assertNull(newer(answering(manifest("1.4.0", vie = "\"\""), path = "/empty")))
        assertNull(newer(answering(manifest("1.4.0", vie = "\"0.4.0\\n0.4.0\""), path = "/lines")))
        assertNull(newer(answering(manifest("1.4.0", vie = "\"${"4".repeat(33)}\""), path = "/long")))
    }

    @Test
    fun whatIsTooLargeToBeAManifestIsNotRead() {
        assertNull(newer(answering(manifest("1.4.0") + " ".repeat(70_000))))
    }

    @Test
    fun aPageThatIsNotGithubsIsNotOffered() {
        assertNull(newer(answering(manifest("1.4.0", notes = "file:///etc/passwd"))))
    }

    @Test
    fun aServerThatNeverAnswersIsGivenUpOn() {
        ServerSocket(0).use { silent ->
            assertNull(runBlocking { newerRelease("1.3.0", "http://127.0.0.1:${silent.localPort}/", timeout = 200.milliseconds) })
        }
    }

    @Test
    fun aServerThatStopsHalfWayIsGivenUpOnAndHungUpOn() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { stalled ->
            var hungUp = false
            val answer = thread {
                stalled.accept().use { socket ->
                    socket.soTimeout = 5_000
                    val input = socket.getInputStream()
                    input.read(ByteArray(4096))
                    socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 1000\r\n\r\n{".toByteArray())
                    // The connection ends, closed or reset, rather than staying silent until the timeout.
                    hungUp = runCatching { while (input.read() >= 0) {} }.exceptionOrNull() !is SocketTimeoutException
                }
            }

            assertNull(runBlocking { newerRelease("1.3.0", "http://127.0.0.1:${stalled.localPort}/", timeout = 500.milliseconds) })
            answer.join()
            assertTrue(hungUp)
        }
    }

    @Test
    fun onlyAnInstalledApplicationAsks() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val store = TimeMachineStore(scope, execute = {})
            val address = answering(manifest("1.4.0"))

            announceNewerRelease(store, version = null, manifest = address)
            assertEquals(emptyList(), asked)

            announceNewerRelease(store, version = "1.3.0", manifest = address)
            assertEquals(Release("0.4.0", Notes), withTimeout(5.seconds) { store.state.first { it.release != null }.release })
        } finally {
            scope.cancel()
        }
    }
}
