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

package com.splendo.kaluga.plugin.helpers

import java.io.File

/**
 * A kind of CI test leg: [testTask] runs the tests of the [compilation] of the Kotlin [target].
 * Its legs are listed under [matrix]; [label] names the target in the job name.
 */
internal data class TestLegKind(val matrix: String, val label: String, val target: String, val compilation: String, val testTask: String)

/** A feature group that CI runs with `gradle -p [dir] <testTask>`. */
internal data class TestGroup(val dir: String, val name: String)

/** A compilation of a module of a [TestGroup] that has Kotlin sources. */
internal data class CompilationWithSources(val target: String, val compilation: String)

internal data class TestLeg(val group: TestGroup, val kind: TestLegKind) {
    fun toJson() = """{"dir":"${group.dir}","name":"${group.name}","target":"${kind.label}","test":"${kind.testTask}"}"""
}

internal val testLegKinds = listOf(
    TestLegKind("appleLegs", "iOS", "iosSimulatorArm64", "test", "iosSimulatorArm64Test"),
    TestLegKind("appleLegs", "macOS", "macosArm64", "test", "macosArm64Test"),
    TestLegKind("appleLegs", "tvOS", "tvosSimulatorArm64", "test", "tvosSimulatorArm64Test"),
    TestLegKind("appleLegs", "watchOS", "watchosSimulatorArm64", "test", "watchosSimulatorArm64Test"),
    TestLegKind("webLegs", "JS", "js", "test", "jsNodeTest"),
    TestLegKind("webLegs", "Wasm", "wasmJs", "test", "wasmJsNodeTest"),
    TestLegKind("androidDeviceLegs", "Android", "android", "deviceTest", "connectedAndroidTest"),
)

/**
 * The legs of each matrix, keyed by [TestLegKind.matrix]: a group gets a leg of a kind when one of its modules compiles that
 * kind's test compilation from at least one Kotlin source file. A source file counts whether or not it declares a test, so a
 * leg is only dropped when it would compile and run nothing.
 */
internal fun testLegs(groups: Map<TestGroup, Set<CompilationWithSources>>, kinds: List<TestLegKind> = testLegKinds): Map<String, List<TestLeg>> {
    val legs = kinds.map { it.matrix }.associateWith { mutableListOf<TestLeg>() }
    groups.forEach { (group, compilations) ->
        kinds.filter { CompilationWithSources(it.target, it.compilation) in compilations }.forEach { kind ->
            legs.getValue(kind.matrix) += TestLeg(group, kind)
        }
    }
    return legs
}

internal fun hasKotlinSources(directories: Iterable<File>): Boolean = directories.any { directory ->
    directory.walkTopDown().any { it.isFile && it.extension == "kt" }
}
