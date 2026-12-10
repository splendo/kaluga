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

package com.splendo.kaluga.bluetooth.fixtures

import kotlinx.coroutines.runBlocking
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

/**
 * The device scenarios and the kaluga players as the tests of an XCTest host, which lists them itself, as XCTest cannot
 * see Kotlin tests. Each test has the class and the name of its test in the module's own tests, so a run reads the same
 * on every host.
 */
object XCTestHost {

    /** The variable that holds the filter of [tests] in the host's environment. */
    const val FILTER_VARIABLE = "KALUGA_BLUETOOTH_TEST_FILTER"

    // The players run until their peer has been idle for a minute, however long the scenarios take.
    private val players = listOf(
        HostTest("KalugaTestPeripheralTest", "playTheTestPeripheral", null) { KalugaTestPeripheral.play() },
        HostTest("KalugaTestCentralTest", "playTheTestCentral", null) { KalugaTestCentral.play() },
    )

    /** Every test, or those [filter] selects, in the syntax of the macOS test binary's `--ktest_filter`. */
    fun tests(filter: String?): List<HostTest> {
        val all = DeviceScenarios.scenarios.map { scenario ->
            // A scenario bounds its own run; the margin covers the setup around it.
            HostTest("${scenario.group.name.removeSuffix("Scenarios")}Test", scenario.name, scenario.timeout + 60.seconds) { scenario.run() }
        } + players
        val selected = filter?.takeIf { it.isNotEmpty() }?.let(::TestFilter) ?: return all
        val testPackage = checkNotNull(XCTestHost::class.qualifiedName).substringBeforeLast('.')
        return all.filter { selected.matches("$testPackage.${it.className}.${it.name}") }
    }
}

/** A test of an XCTest host: [run] it on a thread it may block for up to [timeoutSeconds], or without end when that is `null`. */
class HostTest internal constructor(val className: String, val name: String, private val timeout: Duration?, private val body: suspend () -> Unit) {

    val timeoutSeconds: Double? get() = timeout?.toDouble(DurationUnit.SECONDS)

    fun run(): HostTestResult = runBlocking {
        try {
            body()
            HostTestResult(skipped = null, failure = null)
        } catch (skipped: ScenarioSkipped) {
            HostTestResult(skipped = skipped.reason, failure = null)
        } catch (failure: Throwable) {
            HostTestResult(skipped = null, failure = failure.stackTraceToString())
        }
    }

    override fun toString() = "$className.$name"
}

/** How a [HostTest] ended: passed when neither is set. */
class HostTestResult internal constructor(val skipped: String?, val failure: String?)

/** Positive patterns, then optionally `-` and negative ones, each list separated by `:`, with `*` and `?` as wildcards. */
internal class TestFilter(filter: String) {
    private val positive: List<Regex>
    private val negative: List<Regex>

    init {
        val parts = filter.split('-', limit = 2)
        positive = patterns(parts[0]).ifEmpty { listOf(Regex(".*")) }
        negative = patterns(parts.getOrElse(1) { "" })
    }

    fun matches(name: String) = positive.any { it.matches(name) } && negative.none { it.matches(name) }

    private fun patterns(list: String) = list.split(':').filter { it.isNotEmpty() }.map { pattern ->
        Regex(pattern.split('*').joinToString(".*") { part -> part.split('?').joinToString(".") { Regex.escape(it) } })
    }
}
