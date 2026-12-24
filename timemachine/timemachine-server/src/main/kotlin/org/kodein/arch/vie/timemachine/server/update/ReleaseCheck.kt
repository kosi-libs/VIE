package org.kodein.arch.vie.timemachine.server.update

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.Flow
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.toJavaDuration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.kodein.arch.vie.timemachine.server.model.Release


/** The file of the release GitHub calls the latest, which says what inspector it holds. */
internal const val LatestManifest = "https://github.com/kosi-libs/VIE/releases/latest/download/latest.json"

/** The system property that gives another address for the manifest, to try the notice. */
internal const val ManifestProperty = "vie.inspector.manifest"

/** The system property an installed application is given: the version it was packaged as. */
internal const val VersionProperty = "jpackage.app-version"

/** A manifest is a few hundred bytes: what is much larger is not one, and is not kept in memory. */
private const val LargestManifest = 64 * 1024

/** What a VIE version is made of: what the window shows of the manifest. */
private val VieVersion = Regex("[0-9A-Za-z.+-]{1,32}")

/**
 * The release the manifest at [manifest] describes, when its inspector is newer than [current], or `null`:
 * the same one or an older one, or nothing that can be read. Never throws, except the cancellation of the
 * caller: what goes wrong is printed, and the developer is told nothing.
 */
internal suspend fun newerRelease(current: String, manifest: String, timeout: Duration = 10.seconds): Release? = try {
    runInterruptible(Dispatchers.IO) { read(current, URI(manifest), timeout) }
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    failed(e)
} catch (e: LinkageError) {
    // A packaged runtime that lacks a module of the JDK.
    failed(e)
}

private fun failed(cause: Throwable): Release? {
    println("TimeMachine: could not look for a newer inspector: $cause")
    return null
}

private fun read(current: String, manifest: URI, timeout: Duration): Release? {
    val client = HttpClient.newBuilder()
        // GitHub sends `releases/latest/download` on to the release, then to its storage: without this,
        // nothing is ever read. NORMAL never goes from https to http.
        .followRedirects(HttpClient.Redirect.NORMAL)
        .connectTimeout(timeout.toJavaDuration())
        .build()
    val request = HttpRequest.newBuilder(manifest)
        .header("User-Agent", "VIE-TimeMachine/$current")
        .build()
    val body = HttpResponse.BodyHandler { answer ->
        if (answer.statusCode() == 200) Bounded(LargestManifest) else HttpResponse.BodySubscribers.replacing("")
    }
    // A request's own timeout ends with the headers: the wait is bounded here, the whole answer through.
    val answer = client.sendAsync(request, body)
    val response = try {
        answer.get(timeout.inWholeMilliseconds, TimeUnit.MILLISECONDS)
    } finally {
        // Closes the connection of an answer given up on.
        answer.cancel(true)
    }
    if (response.statusCode() != 200) throw IOException("$manifest answered ${response.statusCode()}")
    val fields = Json.parseToJsonElement(response.body()).jsonObject
    fun text(name: String): String {
        val value = fields.getValue(name).jsonPrimitive
        if (!value.isString) throw IOException("$name is not a string")
        return value.content
    }
    if (!isLater(numbers(text("version")), numbers(current))) return null
    val vie = text("vie")
    if (!VieVersion.matches(vie)) throw IOException("vie is not a version: ${vie.take(64)}")
    // What a click opens: only ever a page of GitHub.
    val notes = text("notes")
    if (!notes.startsWith("https://github.com/")) throw IOException("$notes is not a page of GitHub")
    return Release(vie, notes)
}

/** The body as text, given up on as soon as it is longer than [limit] bytes. */
private class Bounded(private val limit: Int) : HttpResponse.BodySubscriber<String> {
    private val text = CompletableFuture<String>()
    private val bytes = ByteArrayOutputStream()
    private lateinit var subscription: Flow.Subscription

    override fun getBody(): CompletionStage<String> = text

    override fun onSubscribe(subscription: Flow.Subscription) {
        this.subscription = subscription
        subscription.request(Long.MAX_VALUE)
    }

    override fun onNext(item: List<ByteBuffer>) {
        for (buffer in item) {
            if (text.isDone) return
            if (buffer.remaining() > limit - bytes.size()) {
                subscription.cancel()
                text.completeExceptionally(IOException("the manifest is more than $limit bytes"))
            } else {
                bytes.write(ByteArray(buffer.remaining()).also(buffer::get))
            }
        }
    }

    override fun onError(throwable: Throwable) {
        text.completeExceptionally(throwable)
    }

    override fun onComplete() {
        text.complete(bytes.toByteArray().decodeToString())
    }
}

/** Whether [candidate] comes after [current], both the three numbers of a version. */
private fun isLater(candidate: List<Int>, current: List<Int>): Boolean {
    val (mine, theirs) = candidate.zip(current).firstOrNull { (mine, theirs) -> mine != theirs } ?: return false
    return mine > theirs
}

/** The numbers of [version], an `X.Y.Z`. */
private fun numbers(version: String): List<Int> {
    val parts = version.split('.')
    return parts.mapNotNull { it.toIntOrNull() }.takeIf { parts.size == 3 && it.size == 3 }
        ?: throw IOException("${version.take(64)} is not a version X.Y.Z")
}
