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

import java.io.File
import java.io.PrintWriter
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.time.TimeSource

/**
 * Serves the page of a browser test run in the Chrome that listens for its debugging connection on [port]: it waits for
 * that Chrome to start, attaches to it, and then on every [tick] tells the page that the debugging connection is in
 * place ([PageHook.READY_FLAG]) and presses a device picker button the page shows ([PageHook.PICKER_BUTTON]) as a user
 * would, so the page can call `navigator.bluetooth.requestDevice`. [attached] sets up what the page is served with, such
 * as a simulated peripheral, and [chooser] answers the device chooser that call opens. When the connection is lost, as
 * when the test runner starts its browser again, it attaches again; [close] ends it.
 */
class ChromePageServer(
    private val port: Int,
    logs: File,
    private val chooser: (DevToolsSession, (String) -> Unit) -> DeviceChooser,
    private val attached: (browser: DevToolsSession, log: (String) -> Unit) -> AutoCloseable,
    private val tick: Duration = Duration.ofMillis(200),
) : AutoCloseable {

    private val start = TimeSource.Monotonic.markNow()
    private val logFile = PrintWriter(logs.resolve("chrome.log").bufferedWriter(), true)
    private val pageLog = PrintWriter(logs.resolve("page.log").bufferedWriter(), true)
    private val thread = Thread(::serve, "Chrome page server on $port").apply { isDaemon = true }

    @Volatile private var closing = false

    /** What went wrong while the page was served, which the run reports once the tests are done. */
    @Volatile var failure: Throwable? = null
        private set

    fun start() = thread.start()

    fun log(message: String) = synchronized(logFile) { logFile.println("%9.3f %s".format(start.elapsedNow().inWholeMilliseconds / 1000.0, message)) }

    private fun serve() {
        val endpoint = DevToolsEndpoint(port)
        while (!closing) {
            try {
                val browserUrl = waitFor { endpoint.browserUrl() } ?: return
                val page = waitFor { endpoint.targets().firstOrNull { it.type == "page" && it.url.startsWith("http") && it.webSocketDebuggerUrl != null } } ?: return
                log("attaching to ${page.url}")
                DevToolsSession.open("browser", browserUrl).use { browser ->
                    DevToolsSession.open("page", page.webSocketDebuggerUrl!!).use { session ->
                        attached(browser, ::log).use {
                            servePage(session)
                            (browser.listenerFailures + session.listenerFailures).firstOrNull()?.let { throw it }
                        }
                    }
                }
            } catch (e: Exception) {
                if (closing) return
                log("lost Chrome: $e")
                if (failure == null && e !is DevToolsException) failure = e
                Thread.sleep(tick.toMillis())
            }
        }
    }

    private fun servePage(page: DevToolsSession) {
        page.on("Runtime.consoleAPICalled") { event ->
            val text = (event["args"] as? List<*>).orEmpty().joinToString(" ") { (it as Map<*, *>).let { arg -> arg["value"] ?: arg["description"] }.toString() }
            synchronized(pageLog) { pageLog.println("${event["type"]}: $text") }
        }
        page.on("Runtime.exceptionThrown") { event -> synchronized(pageLog) { pageLog.println("exception: ${event.json("exceptionDetails").json("exception")["description"]}") } }
        page.call("Runtime.enable")
        chooser(page, ::log).enable()
        while (!closing) {
            // Not awaited: the chooser that a press opens is answered over this connection while the press is pending.
            val pressed = page.call("Runtime.evaluate", mapOf("expression" to PageHook.TICK, "userGesture" to true, "returnByValue" to true)).json("result")["value"]
            if (pressed == true) log("pressed the device picker button")
            (page.listenerFailures.firstOrNull())?.let { throw it }
            Thread.sleep(tick.toMillis())
        }
    }

    private fun <T : Any> waitFor(probe: () -> T?): T? {
        while (!closing) {
            probe()?.let { return it }
            Thread.sleep(tick.toMillis())
        }
        return null
    }

    override fun close() {
        closing = true
        thread.interrupt()
        thread.join(TimeUnit.SECONDS.toMillis(10))
        logFile.close()
        pageLog.close()
    }

    /** What the page and the debugging connection agree on. */
    object PageHook {
        /** Set on the page's global object once the debugging connection is in place. */
        const val READY_FLAG = "kalugaBluetoothDebuggingConnection"

        /** The button of kaluga's Web Bluetooth scanner that calls `requestDevice`, under its default CSS class prefix. */
        const val PICKER_BUTTON = ".kaluga-bluetooth-button"

        const val TICK = """(() => {
            globalThis.$READY_FLAG = true;
            const button = document.querySelector('$PICKER_BUTTON:not([data-kaluga-pressed])');
            if (!button) return false;
            button.dataset.kalugaPressed = 'true';
            button.click();
            return true;
        })()"""
    }
}

/** Serves the page with Chrome's simulated adapter and the [SimulatedPeripheral] on it, picked in the device chooser by its address. */
fun simulatedPeripheralServer(port: Int, logs: File, schema: LayoutSchema) = ChromePageServer(
    port,
    logs,
    chooser = { page, log -> DeviceChooser(page, log) { id, name -> id == SimulatedPeripheral.ADDRESS || name == SimulatedPeripheral.NAME } },
    attached = { browser, log -> SimulatedPeripheral(browser, schema, log).apply { start() } },
)
