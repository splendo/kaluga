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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TestLegsTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val ios = TestLegKind("apple", "iOS", "iosSimulatorArm64", "test", "iosSimulatorArm64Test")
    private val macos = TestLegKind("apple", "macOS", "macosArm64", "test", "macosArm64Test")
    private val js = TestLegKind("web", "JS", "js", "test", "jsNodeTest")
    private val kinds = listOf(ios, macos, js)

    private val base = TestGroup("base", "base")
    private val lifecycle = TestGroup("lifecycle", "lifecycle")

    @Test
    fun `a group gets a leg only for the compilations with sources`() {
        val legs = testLegs(
            mapOf(
                base to setOf(CompilationWithSources("iosSimulatorArm64", "test"), CompilationWithSources("js", "test")),
                lifecycle to emptySet(),
            ),
            kinds,
        )
        assertEquals(mapOf("apple" to listOf(TestLeg(base, ios)), "web" to listOf(TestLeg(base, js))), legs)
    }

    @Test
    fun `a main compilation with sources makes no leg`() {
        val legs = testLegs(mapOf(base to setOf(CompilationWithSources("macosArm64", "main"))), kinds)
        assertEquals(mapOf("apple" to emptyList<TestLeg>(), "web" to emptyList()), legs)
    }

    @Test
    fun `legs keep the group order and then the kind order`() {
        val legs = testLegs(
            linkedMapOf(
                lifecycle to setOf(CompilationWithSources("macosArm64", "test")),
                base to setOf(CompilationWithSources("macosArm64", "test"), CompilationWithSources("iosSimulatorArm64", "test")),
            ),
            kinds,
        )
        assertEquals(listOf(TestLeg(lifecycle, macos), TestLeg(base, ios), TestLeg(base, macos)), legs.getValue("apple"))
    }

    @Test
    fun `a leg is the matrix entry the workflows read`() {
        assertEquals(
            """{"dir":"bluetooth/core","name":"bluetooth-core","target":"iOS","test":"iosSimulatorArm64Test"}""",
            TestLeg(TestGroup("bluetooth/core", "bluetooth-core"), ios).toJson(),
        )
    }

    @Test
    fun `only a Kotlin file counts as a source`() {
        val empty = temporaryFolder.newFolder("commonTest", "kotlin")
        val resources = temporaryFolder.newFolder("iosTest", "resources").also { it.resolve("data.json").writeText("{}") }
        val missing = temporaryFolder.root.resolve("jsTest/kotlin")
        assertFalse(hasKotlinSources(listOf(empty, resources, missing)))

        empty.resolve("com/splendo").apply { mkdirs() }.resolve("Helper.kt").writeText("internal val helper = 1")
        assertTrue(hasKotlinSources(listOf(missing, empty)))
    }
}
