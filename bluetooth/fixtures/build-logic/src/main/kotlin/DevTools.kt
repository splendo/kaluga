/*
 Copyright 2026 Splendo Consulting B.V. The Netherlands

    Licensed under the Apache License, Version 2.0 (the "License");
    you may not use this file except in compliance with the License.
    You may obtain a copy of the License at

      http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing, software
    distributed under the License is distributed on an "AS IS" BASIS,
    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
    See the License for the specific language governing permissions and
    limitations under the License.

 */

package com.splendo.kaluga.bluetooth.fixtures.scenarios

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger

typealias Json = Map<String, Any?>

class DevToolsException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * One connection to a target of Chrome's DevTools protocol: [call] sends a command and waits for its answer, [on] listens
 * to an event. Events reach their listeners one at a time, in order, on a thread of their own, so a listener may call
 * commands itself. [send] puts a message on the wire, and whatever reads the wire hands each message to [receive].
 */
class DevToolsSession(val name: String, private val send: (String) -> Unit) : AutoCloseable {

    private val ids = AtomicInteger()
    private val pending = ConcurrentHashMap<Int, CompletableFuture<Json>>()
    private val listeners = CopyOnWriteArrayList<Pair<String, (Json) -> Unit>>()
    private val events = Executors.newSingleThreadExecutor { Thread(it, "DevTools events of $name").apply { isDaemon = true } }

    @Volatile private var closedBecause: String? = null

    /** What a listener threw, which would otherwise be lost on the event thread. */
    val listenerFailures = CopyOnWriteArrayList<Throwable>()

    fun callAsync(method: String, params: Json = emptyMap()): CompletableFuture<Json> {
        val answer = CompletableFuture<Json>()
        closedBecause?.let { return answer.apply { completeExceptionally(DevToolsException("$name is closed: $it")) } }
        val id = ids.incrementAndGet()
        pending[id] = answer
        try {
            send(JsonOutput.toJson(mapOf("id" to id, "method" to method, "params" to params)))
        } catch (e: Exception) {
            pending.remove(id)
            answer.completeExceptionally(DevToolsException("$method could not be sent to $name", e))
        }
        return answer
    }

    fun call(method: String, params: Json = emptyMap(), timeout: Duration = Duration.ofSeconds(10)): Json = try {
        callAsync(method, params).get(timeout.toMillis(), TimeUnit.MILLISECONDS)
    } catch (e: TimeoutException) {
        throw DevToolsException("$name did not answer $method within $timeout", e)
    } catch (e: ExecutionException) {
        throw e.cause as? DevToolsException ?: DevToolsException("$method failed on $name", e.cause)
    }

    fun on(method: String, listener: (Json) -> Unit) {
        listeners += method to listener
    }

    fun receive(text: String) {
        @Suppress("UNCHECKED_CAST")
        val message = JsonSlurper().parseText(text) as Json
        val id = (message["id"] as? Number)?.toInt()
        if (id != null) {
            val answer = pending.remove(id) ?: return
            val error = message["error"] as? Map<*, *>
            if (error != null) answer.completeExceptionally(DevToolsException("${error["message"]} (${error["code"]})")) else answer.complete(message.json("result"))
            return
        }
        val method = message["method"] as? String ?: return
        val params = message.json("params")
        events.execute {
            listeners.filter { it.first == method }.forEach { (_, listener) ->
                try {
                    listener(params)
                } catch (e: Exception) {
                    listenerFailures += e
                }
            }
        }
    }

    /** Waits until the listeners have seen every event received so far. */
    internal fun awaitEvents() {
        events.submit { }.get(10, TimeUnit.SECONDS)
    }

    /** Fails every command still waiting for an answer, and every later one, with [reason]. */
    fun closed(reason: String) {
        closedBecause = reason
        pending.keys.toList().forEach { id -> pending.remove(id)?.completeExceptionally(DevToolsException("$name closed while waiting: $reason")) }
    }

    override fun close() {
        closed("closed")
        events.shutdownNow()
    }

    companion object {
        /** Opens the web socket at [url], a target's `webSocketDebuggerUrl`. */
        fun open(name: String, url: String, client: HttpClient = HttpClient.newHttpClient()): DevToolsSession {
            lateinit var session: DevToolsSession
            val sending = Any()
            val socket = CompletableFuture<WebSocket>()
            session = DevToolsSession(name) { text ->
                // A web socket takes one message at a time.
                synchronized(sending) { socket.get().sendText(text, true).get(10, TimeUnit.SECONDS) }
            }
            val opened = client.newWebSocketBuilder().buildAsync(
                URI(url),
                object : WebSocket.Listener {
                    private val text = StringBuilder()

                    override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
                        text.append(data)
                        if (last) {
                            val message = text.toString()
                            text.setLength(0)
                            session.receive(message)
                        }
                        webSocket.request(1)
                        return null
                    }

                    override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String): CompletionStage<*>? {
                        session.closed("closed by Chrome ($statusCode $reason)")
                        return null
                    }

                    override fun onError(webSocket: WebSocket, error: Throwable) {
                        session.closed("failed: $error")
                    }
                },
            )
            socket.complete(opened.get(10, TimeUnit.SECONDS))
            return session
        }
    }
}

@Suppress("UNCHECKED_CAST")
fun Json.json(key: String): Json = this[key] as? Json ?: emptyMap()

/** The HTTP endpoints of Chrome's debugging port on this machine. */
class DevToolsEndpoint(val port: Int, private val client: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()) {

    data class Target(val type: String, val url: String, val webSocketDebuggerUrl: String?)

    /** The browser's own `webSocketDebuggerUrl`, or `null` while nothing listens on the port. */
    fun browserUrl(): String? = get("/json/version")?.let { (parse(it) as Map<*, *>)["webSocketDebuggerUrl"] as? String }

    fun targets(): List<Target> = get("/json/list")?.let(::parseTargets).orEmpty()

    private fun get(path: String): String? = try {
        val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port$path")).timeout(Duration.ofSeconds(5)).build()
        client.send(request, HttpResponse.BodyHandlers.ofString()).takeIf { it.statusCode() == 200 }?.body()
    } catch (_: java.io.IOException) {
        null
    }

    companion object {
        private fun parse(text: String) = JsonSlurper().parseText(text)

        fun parseTargets(text: String): List<Target> = (parse(text) as List<*>).map {
            val target = it as Map<*, *>
            Target(target["type"].toString(), target["url"].toString(), target["webSocketDebuggerUrl"] as? String)
        }
    }
}
