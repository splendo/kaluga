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

import com.google.devtools.ksp.getClassDeclarationByName
import com.google.devtools.ksp.processing.Resolver
import com.google.devtools.ksp.processing.SymbolProcessor
import com.google.devtools.ksp.processing.SymbolProcessorEnvironment
import com.google.devtools.ksp.processing.SymbolProcessorProvider
import com.google.devtools.ksp.symbol.KSAnnotated
import com.google.devtools.ksp.symbol.KSClassDeclaration
import com.google.devtools.ksp.symbol.KSType
import com.splendo.kaluga.bytes.annotations.Lacks
import com.tschuchort.compiletesting.KotlinCompilation
import com.tschuchort.compiletesting.SourceFile
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * The `@Lacks` a generated view or frame carries for each thing it cannot do, read back as code generated from the layout
 * reads it: from the generated sources a round later in the same module, and from the classpath in another module.
 */
@OptIn(ExperimentalCompilerApi::class)
class LacksTest {

    private val layouts = layoutSource(
        """
        @BytesLayout
        interface Plain {
            val value: Byte
        }

        @BytesLayout
        @Prefix([0xF1.toByte()])
        @Postfix([0xF2.toByte()])
        @ByteStuffed
        interface Stuffed {
            val value: Byte
        }

        @BytesLayout
        interface Items {
            @ByteStuffedCobs
            val values: List<Byte>
        }

        @BytesLayout
        @Prefix([0xF1.toByte()])
        @Postfix([0xF2.toByte()])
        @ByteStuffed
        interface Both {
            val command: Byte
            @ByteStuffedCobs
            val values: List<Byte>
        }

        @BytesLayout
        @Prefix([0x10])
        sealed interface Event {
            @BytesLayout
            @SerializedByteValue(0x01)
            interface Tap : Event {
                @ByteStuffedCobs
                val values: List<Byte>
            }
        }
        """,
    )

    private val inPlace = "IN_PLACE_ENCODING (it is byte-stuffed as a whole, so its view holds the frame unstuffed)"
    private val zeroCopy = "ZERO_COPY_READS (its view reads the items of a byte-stuffed collection from an unstuffed copy)"

    private val expected = mapOf(
        "test.PlainView" to "",
        "test.PlainData" to "",
        "test.StuffedView" to inPlace,
        "test.StuffedData" to "",
        "test.ItemsView" to zeroCopy,
        "test.BothView" to "$inPlace, $zeroCopy",
        "test.EventFrame" to zeroCopy,
    )

    private fun BytesCompilation.reported(): Map<String, String> = result.messages.lines().mapNotNull { line ->
        line.substringAfter("$LACKS_OF ", "").takeIf { it.isNotEmpty() }?.split(":", limit = 2)?.let { (name, lacks) -> name to lacks.trim() }
    }.toMap()

    @Test
    fun `a generated view or frame records what it lacks, and a complete class nothing`() {
        val compilation = BytesCompilation(layouts, generate = "DATA,VIEW")
        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        assertContains(
            compilation.generatedFile("BothView.kt"),
            "@Lacks(\n    MissingFeature.IN_PLACE_ENCODING,\n    \"it is byte-stuffed as a whole, so its view holds the frame unstuffed\",\n)\n" +
                "@Lacks(\n    MissingFeature.ZERO_COPY_READS,\n    \"its view reads the items of a byte-stuffed collection from an unstuffed copy\",\n)\n" +
                "public value class BothView(",
        )
        // The writing view is reached from the read-only one, so it records nothing itself.
        assertEquals(2, Regex("@Lacks").findAll(compilation.generatedFile("BothView.kt")).count())
        listOf("PlainView.kt", "PlainData.kt", "StuffedData.kt", "BothData.kt").forEach { assertFalse("Lacks" in compilation.generatedFile(it), it) }
    }

    @Test
    fun `what a class lacks is read from the generated sources of the same module a round later`() {
        val compilation = BytesCompilation(layouts, generate = "DATA,VIEW", processors = listOf(LacksReaderProvider(expected.keys)))
        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        assertEquals(expected, compilation.reported())
    }

    @Test
    fun `what a class lacks is read from the classpath in another module`() {
        val producer = BytesCompilation(layouts, generate = "DATA,VIEW")
        assertEquals(KotlinCompilation.ExitCode.OK, producer.result.exitCode, producer.result.messages)
        val consumer = BytesCompilation(
            SourceFile.kotlin("Consumer.kt", "package consumer\n\nval unused = 0\n"),
            processors = listOf(LacksReaderProvider(expected.keys)),
            classpaths = listOf(producer.result.outputDirectory),
        )
        assertEquals(KotlinCompilation.ExitCode.OK, consumer.result.exitCode, consumer.result.messages)
        assertEquals(expected, consumer.reported())
    }

    /** Reports the `@Lacks` of each of [classes] once it is there to read them from. */
    private class LacksReaderProvider(private val classes: Set<String>) : SymbolProcessorProvider {
        override fun create(environment: SymbolProcessorEnvironment): SymbolProcessor = object : SymbolProcessor {
            private val pending = classes.toMutableSet()

            override fun process(resolver: Resolver): List<KSAnnotated> {
                pending.toList().forEach { name ->
                    val generated = resolver.getClassDeclarationByName(name) ?: return@forEach
                    val lacks = generated.annotations.filter { it.shortName.asString() == Lacks::class.simpleName }.map { lacks ->
                        val feature = lacks.arguments[0].value.let { (it as? KSType)?.declaration ?: it as KSClassDeclaration }.simpleName.asString()
                        "$feature (${lacks.arguments[1].value})"
                    }
                    environment.logger.warn("$LACKS_OF $name: ${lacks.joinToString()}")
                    pending -= name
                }
                return emptyList()
            }
        }
    }

    private companion object {
        const val LACKS_OF = "lacks of"
    }
}
