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
package com.splendo.kaluga.bytes.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** `@Signed`, which says the bytes of a `ByteArray` are numbers: a property's type says so for anything else. */
@OptIn(ExperimentalCompilerApi::class)
class SignedTest {

    @Test
    fun `accepts a ByteArray or a collection of Byte`() {
        val compilation = BytesCompilation(
            layoutSource(
                """
                @BytesLayout
                interface Trims {
                    @Signed @Count(3) val raw: ByteArray
                    @Signed val values: List<Byte>
                    @Signed @Unsized val rest: Set<Byte>
                }
                """,
            ),
        )

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
    }

    @Test
    fun `rejects it where the type already says`() {
        listOf(
            "@Signed val value: Byte" to "value",
            "@Signed val value: UByte" to "value",
            "@Signed val values: List<UByte>" to "values",
            "@Signed val values: List<Short>" to "values",
            "@Signed val text: String" to "text",
        ).forEach { (property, name) ->
            val compilation = BytesCompilation(
                layoutSource(
                    """
                    @BytesLayout
                    interface Mistaken {
                        $property
                    }
                    """,
                ),
            )
            val message = "@Signed on $name of test.Mistaken only applies to a ByteArray or a collection of Byte items; a number's type says whether it is signed"
            assertTrue(compilation.kspErrors.any { message in it }, compilation.result.messages)
        }
    }
}
