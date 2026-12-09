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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A [DevToolsSession] whose other end answers each command at once with what [answer] gives for it, and records what was
 * sent.
 */
class FakeChrome(private val answer: (method: String, params: Json) -> Json? = { _, _ -> emptyMap() }) {
    val sent = CopyOnWriteArrayList<Pair<String, Json>>()
    val session: DevToolsSession = DevToolsSession("fake") { text ->
        @Suppress("UNCHECKED_CAST")
        val message = JsonSlurper().parseText(text) as Json
        val method = message["method"].toString()
        val params = message.json("params")
        sent += method to params
        val result = answer(method, params)
        val reply = when (result) {
            null -> mapOf("id" to message["id"], "error" to mapOf("code" to -32000, "message" to "refused"))
            else -> mapOf("id" to message["id"], "result" to result)
        }
        session.receive(JsonOutput.toJson(reply))
    }

    fun event(method: String, params: Json) {
        session.receive(JsonOutput.toJson(mapOf("method" to method, "params" to params)))
        session.awaitEvents()
    }

    fun sentOf(method: String) = sent.filter { it.first == method }.map { it.second }
}

class DevToolsTest {

    @Test
    fun answersACommandByItsId() {
        val chrome = FakeChrome { method, params -> if (method == "Runtime.evaluate") mapOf("result" to mapOf("value" to params["expression"])) else null }
        assertEquals("1 + 1", chrome.session.call("Runtime.evaluate", mapOf("expression" to "1 + 1")).json("result")["value"])
        val refused = assertThrows(DevToolsException::class.java) { chrome.session.call("Nothing.here") }
        assertTrue(refused.message!!.contains("refused"))
    }

    @Test
    fun hasEventsReachTheirListenersInOrderWhereTheyMayCallCommands() {
        val chrome = FakeChrome()
        val seen = CopyOnWriteArrayList<Any?>()
        chrome.session.on("Some.event") {
            seen += it["n"]
            chrome.session.call("Some.answer", mapOf("n" to it["n"]))
        }
        (1..3).forEach { chrome.event("Some.event", mapOf("n" to it)) }
        assertEquals(listOf(1, 2, 3), seen)
        assertEquals(listOf(1, 2, 3), chrome.sentOf("Some.answer").map { it["n"] })
    }

    @Test
    fun failsWhatWaitsOnceClosed() {
        val silent = DevToolsSession("silent") { }
        val waiting = silent.callAsync("Never.answered")
        silent.closed("Chrome went away")
        assertTrue(waiting.isCompletedExceptionally)
        assertThrows(DevToolsException::class.java) { silent.call("After.close") }
    }

    @Test
    fun readsTheTargetsOfTheDebuggingPort() {
        val targets = DevToolsEndpoint.parseTargets(
            """[{"type":"page","url":"http://localhost:9876/","webSocketDebuggerUrl":"ws://127.0.0.1:9222/devtools/page/A"},
                {"type":"service_worker","url":"chrome://x"}]""",
        )
        assertEquals(DevToolsEndpoint.Target("page", "http://localhost:9876/", "ws://127.0.0.1:9222/devtools/page/A"), targets[0])
        assertNull(targets[1].webSocketDebuggerUrl)
    }
}
