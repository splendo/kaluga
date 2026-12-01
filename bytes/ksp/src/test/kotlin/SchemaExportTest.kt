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

import com.splendo.kaluga.bytes.schema.Definition
import com.splendo.kaluga.bytes.schema.DefinitionReference
import com.splendo.kaluga.bytes.schema.Schema
import com.splendo.kaluga.bytes.schema.Type
import com.tschuchort.compiletesting.KotlinCompilation
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The schema export: the resolved layouts of a module as one JSON file a codec generator in another language reads. */
@OptIn(ExperimentalCompilerApi::class)
class SchemaExportTest {

    private val layouts = layoutSource(
        """
        /**
         * A reading of a sensor,
         * in the unit its flag says.
         */
        @BytesLayout
        interface Sample {
            /** Whether the reading is in kelvin rather than degrees. */
            @FlagIndex(0) val kelvin: Boolean
            @FlagIndex(1) @Size(Length.`8_BIT`) @Size(Length.`16_BIT`) val reading: Int
            val scale: UByte
        }

        /** The time step every record starts with. */
        interface Timed {
            /** The step from the record before, in the width its flag bits say. */
            @FlagIndex(0) @Size(Length.`8_BIT`) @Size(Length.`16_BIT`) @Size(Length.`32_BIT`) val step: Int
        }

        /** A record of the stream: a type, a length and the bytes the length counts. */
        @BytesLayout
        @LengthPrefix
        sealed interface Record {
            @BytesLayout
            @SerializedByteValue(0x20)
            interface Temperature : Record, Timed {
                val sample: Sample
            }

            /** Humidity, with the raw word appended since a later version. */
            @BytesLayout
            @SerializedByteValue(0x21)
            interface Humidity : Record, Timed {
                val sample: Sample
                @Trailing val raw: UShort?
            }

            @BytesLayout
            @SerializedByteValue(0x30)
            interface Log : Record, Timed {
                @MaxLength(32) @Unsized val text: String
            }

            /** A record of a type this version does not know, kept as its bytes. */
            @BytesLayout
            @Fallback
            interface Unknown : Record, Timed {
                @Discriminator val type: UByte
                @Unsized val payload: ByteArray
            }
        }

        /** A chunk of the stream: its header, then its records to the end. */
        @BytesLayout
        interface Chunk {
            @FlagIndex(0) @FlagWidth(4) val rewinds: UByte
            @FlagIndex(4) val fill: Boolean
            @FlagIndex(5) val mode: Mode
            val first: UInt
            @Unsized val records: List<Record>
        }

        /** What the device is doing. */
        @Serializable
        enum class Mode {
            /** Nothing is running. */
            @SerializedByteValue(0x01) IDLE,
            @SerializedByteValue(0x02) RUNNING,
        }

        /** The profile a connection runs. */
        @Serializable
        sealed interface Profile {
            /** The profile every device supports. */
            @Serializable @SerializedByteValue(0x01) data object Legacy : Profile
            @Serializable @SerializedByteValue(0x02) data object Native : Profile
            /** A profile this version does not know. */
            @Serializable @Fallback data class Unknown(@Discriminator val raw: UByte) : Profile
        }

        /** How a reading was taken. */
        @BytesLayout
        interface Options {
            /** The reading is in kelvin. */
            @FlagIndex(0) val kelvin: Boolean
            @FlagIndex(3) val calibrated: Boolean
            /** The bits a later version sets. */
            @OtherFlags val other: UByte
        }

        @Serializable
        enum class Code {
            @SerializedByteValue(0x00, 0x10) START,
            @SerializedByteValue(0x00, 0x20) STOP,
        }

        @BytesLayout
        @com.splendo.kaluga.bytes.annotations.ByteOrder(ByteOrder.MOST_SIGNIFICANT_FIRST, excludeStructure = true)
        @Prefix([0x7E])
        @Checksum(8, 0x07u, 0x00u)
        interface Status {
            val mode: Mode
            val profile: Profile
            val options: Options
            val code: Code
            val modes: List<Mode>
            val uptime: UInt
            val sample: Sample
            @MaxLength(4) val tags: List<UByte>
            @Signed @Count(3) val trims: ByteArray
            @Reserved(after = 1) val mask: ByteArray
            @DeltaCoded(Length.`8_BIT`) val history: List<Short>
        }
        """,
    )

    @Test
    fun `exports the layouts of the module`() {
        val compilation = BytesCompilation(layouts, options = mapOf("exportSchema" to "true"))

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        assertEquals(EXPECTED.trimIndent() + "\n", compilation.generatedFile("bytes-layouts.json"))
    }

    @Test
    fun `exports a sealed layout of hand-written options as the enumeration a hand-rolled one is`() {
        val compilation = BytesCompilation(
            layoutSource(
                """
                @Serializable
                sealed interface Profile {
                    /** The profile every device supports. */
                    @Serializable @SerializedByteValue(0x01) data object Legacy : Profile
                    @Serializable @Fallback data class Unknown(@Discriminator val raw: UByte) : Profile
                }

                @BytesLayout
                sealed interface Tier {
                    /** The profile every device supports. */
                    @SerializedByteValue(0x01) data object Legacy : Tier
                    @Fallback data class Unknown(@Discriminator val raw: UByte) : Tier
                }

                @BytesLayout
                sealed interface Gear {
                    @SerializedByteValue(0x01) data object Idle : Gear
                    @BytesLayout @SerializedByteValue(0x02) interface Level : Gear { val value: Short }
                    @Fallback data class Unknown(@Discriminator val raw: UByte) : Gear
                }

                @BytesLayout
                interface Holder {
                    val profile: Profile
                    val tier: Tier
                    val gear: Gear
                }
                """,
            ),
            options = mapOf("exportSchema" to "true"),
        )

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        val schema = Schema.read(compilation.generatedFile("bytes-layouts.json"))
        val fields = assertIs<Type.Structure>(assertIs<Definition>(schema.layouts["Holder"]).type).fields.associateBy { it.name }
        assertEquals("Profile", fields.getValue("profile").definition)
        assertEquals("Tier", fields.getValue("tier").definition)
        assertEquals(schema.definitions.getValue("Profile"), schema.definitions.getValue("Tier"))
        assertEquals(DefinitionReference("Tier"), schema.layouts["Tier"])
        val gear = assertIs<Type.Sealed>(schema.definitions.getValue(fields.getValue("gear").definition!!).type)
        assertEquals(listOf("Idle", "Level", "Unknown"), gear.options.map { it.name })
        assertEquals("Unknown", gear.fallback)
        assertEquals(mapOf("Idle" to "01", "Level" to "02"), gear.discriminators)
    }

    @Test
    fun `names layouts by their nesting when their simple names clash`() {
        val compilation = BytesCompilation(
            layoutSource(
                """
                @BytesLayout
                interface Reading {
                    @BytesLayout
                    interface Value {
                        val raw: UByte
                    }
                    val value: Value
                }

                @BytesLayout
                interface Setting {
                    @BytesLayout
                    interface Value {
                        val level: UShort
                    }
                    val value: Value
                }
                """,
            ),
            options = mapOf("exportSchema" to "true"),
        )

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        val schema = compilation.generatedFile("bytes-layouts.json")
        assertContains(schema, "{ \"name\": \"value\", \"definition\": \"Reading.Value\" }")
        assertContains(schema, "{ \"name\": \"value\", \"definition\": \"Setting.Value\" }")
        assertContains(schema, "\"Reading.Value\": {")
    }

    @Test
    fun `names an enumeration by its nesting when its simple name clashes with a layout's`() {
        val compilation = BytesCompilation(
            layoutSource(
                """
                @BytesLayout
                interface Reading {
                    @Serializable
                    enum class Unit {
                        @SerializedByteValue(0x01) CELSIUS,
                        @SerializedByteValue(0x02) KELVIN,
                    }
                    val unit: Unit
                }

                @BytesLayout
                interface Setting {
                    @BytesLayout
                    interface Unit {
                        val raw: UByte
                    }
                    val unit: Unit
                }
                """,
            ),
            options = mapOf("exportSchema" to "true"),
        )

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        val schema = compilation.generatedFile("bytes-layouts.json")
        assertContains(schema, "{ \"name\": \"unit\", \"definition\": \"Reading.Unit\" }")
        assertContains(schema, "{ \"name\": \"unit\", \"definition\": \"Setting.Unit\" }")
        assertContains(schema, "\"Reading.Unit\": {")
    }

    @Test
    fun `writes no schema without the option, nor for a pass that owns no layout`() {
        assertTrue(BytesCompilation(layouts).generatedFiles.none { it.name == "bytes-layouts.json" })
    }

    @Test
    fun `leaves out a layout the schema cannot describe`() {
        val compilation = BytesCompilation(
            layoutSource(
                """
                @Serializable
                enum class Kind { ONE, TWO }

                @BytesLayout
                interface Named {
                    val kind: Kind
                }

                @BytesLayout
                interface Plain {
                    val id: UByte
                }
                """,
            ),
            options = mapOf("exportSchema" to "true"),
        )

        assertEquals(KotlinCompilation.ExitCode.OK, compilation.result.exitCode, compilation.result.messages)
        val warning = "@BytesLayout test.Named is left out of the schema: The schema cannot describe the enum of 'kind', " +
            "whose entries are identified by the bytes of their names"
        assertTrue(compilation.result.messages.lines().any { it.startsWith("w: [ksp]") && warning in it }, compilation.result.messages)
        val schema = compilation.generatedFile("bytes-layouts.json")
        assertContains(schema, "\"Plain\": {")
        assertTrue("Named" !in schema && "u8" !in schema, schema)
    }

    private companion object {
        val EXPECTED = """
{
  "format": "kaluga-bytes-layout",
  "version": 2,
  "source": "The @BytesLayout interfaces of Generated, exported by the Kaluga bytes KSP processor",
  "layouts": {
    "Chunk": {
      "doc": "A chunk of the stream: its header, then its records to the end.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "rewinds", "bits": [0, 4], "type": { "kind": "natural", "flag_bits": 4 } },
          { "name": "fill", "bits": [4, 1], "type": { "kind": "bool" } },
          {
            "name": "mode",
            "bits": [5, 1],
            "type": {
              "kind": "enum",
              "open": false,
              "values": [
                { "name": "IDLE", "doc": "Nothing is running.", "value": 0 },
                { "name": "RUNNING", "value": 1 }
              ]
            }
          },
          { "name": "first", "type": { "kind": "natural", "lengths": [32] } },
          { "name": "records", "order": "lsb", "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "definition": "Record" } } }
        ]
      }
    },
    "Options": {
      "doc": "How a reading was taken.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "kelvin", "doc": "The reading is in kelvin.", "bits": [0, 1], "type": { "kind": "bool" } },
          { "name": "calibrated", "bits": [3, 1], "type": { "kind": "bool" } },
          { "name": "other", "doc": "The bits a later version sets.", "type": { "kind": "other_flags", "definition": "u8" } }
        ]
      }
    },
    "Record": { "definition": "Record" },
    "Sample": { "definition": "Sample" },
    "Status": {
      "order": "lsb",
      "value_order": "msb",
      "frame": { "prefix": "7e", "checksum": { "width": 8, "polynomial": "7", "init": "0", "xor_out": "0", "reflect_in": false, "reflect_out": false } },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "mode", "definition": "Mode" },
          { "name": "profile", "definition": "Profile" },
          { "name": "options", "definition": "Options" },
          { "name": "code", "definition": "Code" },
          {
            "name": "modes",
            "order": "lsb",
            "value_order": "msb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "definition": "Mode" } }
          },
          { "name": "uptime", "type": { "kind": "natural", "lengths": [32] } },
          { "name": "sample", "definition": "Sample#2" },
          {
            "name": "tags",
            "order": "lsb",
            "value_order": "msb",
            "max_length": 4,
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          },
          {
            "name": "trims",
            "order": "lsb",
            "value_order": "msb",
            "type": { "kind": "list", "marking": { "kind": "fixed_count", "count": 3 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8], "signed": true } } }
          },
          {
            "name": "mask",
            "order": "lsb",
            "value_order": "msb",
            "reserved": [0, 1],
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          },
          {
            "name": "history",
            "order": "lsb",
            "value_order": "msb",
            "type": {
              "kind": "list",
              "marking": { "kind": "unmarked" },
              "delta": { "step": 8 },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [16], "signed": true } }
            }
          }
        ]
      }
    }
  },
  "definitions": {
    "Timed": {
      "doc": "The time step every record starts with.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "step",
            "doc": "The step from the record before, in the width its flag bits say.",
            "bits": [0, 2],
            "type": { "kind": "natural", "lengths": [8, 16, 32], "signed": true }
          }
        ]
      }
    },
    "Sample": {
      "doc": "A reading of a sensor,\nin the unit its flag says.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "kelvin", "doc": "Whether the reading is in kelvin rather than degrees.", "bits": [0, 1], "type": { "kind": "bool" } },
          { "name": "reading", "bits": [1, 1], "type": { "kind": "natural", "lengths": [8, 16], "signed": true } },
          { "name": "scale", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "Record": {
      "doc": "A record of the stream: a type, a length and the bytes the length counts.",
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "length_prefix": "prefix8",
        "base": "Timed",
        "fallback": "Unknown",
        "discriminators": { "Humidity": "21", "Log": "30", "Temperature": "20" },
        "options": [
          {
            "name": "Humidity",
            "doc": "Humidity, with the raw word appended since a later version.",
            "type": {
              "kind": "struct",
              "base": "Timed",
              "fields": [
                { "name": "sample", "definition": "Sample" },
                { "name": "raw", "trailing": true, "type": { "kind": "natural", "lengths": [16] } }
              ]
            }
          },
          {
            "name": "Log",
            "type": {
              "kind": "struct",
              "base": "Timed",
              "fields": [
                { "name": "text", "max_length": 32, "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "unmarked" } } }
              ]
            }
          },
          {
            "name": "Temperature",
            "type": {
              "kind": "struct",
              "base": "Timed",
              "fields": [
                { "name": "sample", "definition": "Sample" }
              ]
            }
          },
          {
            "name": "Unknown",
            "doc": "A record of a type this version does not know, kept as its bytes.",
            "type": {
              "kind": "struct",
              "base": "Timed",
              "fields": [
                { "name": "type", "type": { "kind": "discriminator", "lengths": [8] } },
                {
                  "name": "payload",
                  "order": "lsb",
                  "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
                }
              ]
            }
          }
        ]
      }
    },
    "u8": { "type": { "kind": "natural", "lengths": [8] } },
    "Mode": {
      "doc": "What the device is doing.",
      "type": {
        "kind": "enum",
        "definition": "u8",
        "open": false,
        "values": [
          { "name": "IDLE", "doc": "Nothing is running.", "value": 1 },
          { "name": "RUNNING", "value": 2 }
        ]
      }
    },
    "Profile": {
      "doc": "The profile a connection runs.",
      "type": {
        "kind": "enum",
        "definition": "u8",
        "open": true,
        "values": [
          { "name": "Legacy", "doc": "The profile every device supports.", "value": 1 },
          { "name": "Native", "value": 2 }
        ]
      }
    },
    "Options": {
      "doc": "How a reading was taken.",
      "order": "lsb",
      "value_order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "kelvin", "doc": "The reading is in kelvin.", "bits": [0, 1], "type": { "kind": "bool" } },
          { "name": "calibrated", "bits": [3, 1], "type": { "kind": "bool" } },
          { "name": "other", "doc": "The bits a later version sets.", "type": { "kind": "other_flags", "definition": "u8" } }
        ]
      }
    },
    "u16": { "type": { "kind": "natural", "lengths": [16] } },
    "Code": {
      "order": "msb",
      "type": {
        "kind": "enum",
        "definition": "u16",
        "open": false,
        "values": [
          { "name": "START", "value": 16 },
          { "name": "STOP", "value": 32 }
        ]
      }
    },
    "Sample#2": {
      "doc": "A reading of a sensor,\nin the unit its flag says.",
      "order": "lsb",
      "value_order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "kelvin", "doc": "Whether the reading is in kelvin rather than degrees.", "bits": [0, 1], "type": { "kind": "bool" } },
          { "name": "reading", "bits": [1, 1], "type": { "kind": "natural", "lengths": [8, 16], "signed": true } },
          { "name": "scale", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    }
  }
}
        """
    }
}
