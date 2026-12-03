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

package com.splendo.kaluga.bytes.schema

// What the validation suite of the bytes plugin exports, in parts as the JVM caps a string constant at 64 KiB.
internal val validationSchema = listOf(
    """{
  "format": "kaluga-bytes-layout",
  "version": 2,
  "source": "The @BytesLayout interfaces of ValidationFormatCommonMain, exported by the Kaluga bytes KSP processor",
  "layouts": {
    "AliasFixtures.Inner": { "definition": "AliasFixtures.Inner" },
    "Aliased": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "maybe", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "inner", "definition": "AliasFixtures.Inner" },
          {
            "name": "inners",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "definition": "AliasFixtures.Inner" } }
          },
          {
            "name": "numbers",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [16], "signed": true } } }
          }
        ]
      }
    },
    "Batch": {
      "doc": "Fixed-size samples in a counted list.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "samples",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "definition": "Sample" } }
          },
          { "name": "after", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "BatteryLevel": { "definition": "BatteryLevel" },
    "BigEndianFields": { "definition": "BigEndianFields" },
    "BigEndianFrame": {
      "order": "lsb",
      "value_order": "msb",
      "frame": { "prefix": "aa 55", "postfix": "55", "checksum": { "width": 16, "polynomial": "8005", "init": "0", "xor_out": "0", "reflect_in": true, "reflect_out": true } },
      "type": {
        "kind": "sealed",
        "discriminators": { "EmptyVariant": "12 00 00" },
        "options": [
          { "name": "EmptyVariant", "type": { "kind": "struct", "fields": [] } }
        ]
      }
    },
    "BigEndianPartsReading": {
      "order": "lsb",
      "value_order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "reading", "definition": "SensorReading" }
        ]
      }
    },
    "BigEndianStuffedFrame": {
      "order": "lsb",
      "value_order": "msb",
      "frame": { "prefix": "f1", "postfix": "f2", "stuffing": { "kind": "csafe", "escape": "f3", "mask": "03" } },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "value", "type": { "kind": "natural", "lengths": [16] } }
        ]
      }
    },
    "ByOrdinalPerVariantOverrideFixtures.Packet": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "value", "definition": "OverrideOrdinal" }
        ]
      }
    },
    "ByteOrderExcludeStructureEncodesSequentiallyFixtures.Frame": {
      "order": "lsb",
      "value_order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [16] } },
          { "name": "b", "order": "lsb", "type": { "kind": "natural", "lengths": [16] } },
          { "name": "c", "type": { "kind": "natural", "lengths": [16] } }
        ]
      }
    },
    "ByteOrderExcludeStructureNestedInsideLsbParentAllowedFixtures.Outer": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "inner", "definition": "BigEndianFields" }
        ]
      }
    },
    "CSafeChecksummedFrame": {
      "order": "lsb",
      "frame": {
        "prefix": "f1",
        "postfix": "f2",
        "checksum": { "width": 8, "polynomial": "7", "init": "0", "xor_out": "0", "reflect_in": false, "reflect_out": false },
        "stuffing": { "kind": "csafe", "escape": "f3", "mask": "03" }
      },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "command", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "value", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "CSafeFrame": {
      "order": "lsb",
      "frame": { "prefix": "f1", "postfix": "f2", "stuffing": { "kind": "csafe", "escape": "f3", "mask": "03" } },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "command", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "value", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "CSafePacket": {
      "order": "lsb",
      "frame": { "prefix": "f1", "postfix": "f2", "stuffing": { "kind": "csafe", "escape": "f3", "mask": "03" } },
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "content",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          }
        ]
      }
    },
    "CSafeStringWithEscapedTerminalFixtures.Holder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "name",
            "frame": { "stuffing": { "kind": "csafe", "escape": "f3", "mask": "03" }, "terminator": "f0" },
            "type": { "kind": "text", "encoding": "ascii", "marking": { "kind": "stuffed", "stuffing": { "kind": "csafe", "escape": "f3", "mask": "03" }, "terminator": "f0" } }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "Calibration": {
      "doc": "Calibration blocks told apart by their size alone.",
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "size_dispatch": { "88": "CalibrationA", "36": "CalibrationB", "28": "CalibrationC", "52": "CalibrationD" },
        "discriminators": {
          "CalibrationA": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 46 69 78 65 64 43 6f 75 6e 74 46 69 78 74 75 72 65 73 2e 43 61 6c 69 62 72 61 74 69 6f 6e 41",
          "CalibrationB": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 46 69 78 65 64 43 6f 75 6e 74 46 69 78 74 75 72 65 73 2e 43 61 6c 69 62 72 61 74 69 6f 6e 42",
          "CalibrationC": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 46 69 78 65 64 43 6f 75 6e 74 46 69 78 74 75 72 65 73 2e 43 61 6c 69 62 72 61 74 69 6f 6e 43",
          "CalibrationD": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 46 69 78 65 64 43 6f 75 6e 74 46 69 78 74 75 72 65 73 2e 43 61 6c 69 62 72 61 74 69 6f 6e 44"
        },
        "options": [
          {
            "name": "CalibrationA",
            "type": {
              "kind": "struct",
              "fields": [
                {
                  "name": "block",
                  "order": "lsb",
                  "type": { "kind": "list", "marking": { "kind": "fixed_count", "count": 88 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
                }
              ]
            }
          },
          {
            "name": "CalibrationB",
            "type": {
              "kind": "struct",
              "fields": [
                {
                  "name": "block",
                  "order": "lsb",
                  "type": { "kind": "list", "marking": { "kind": "fixed_count", "count": 36 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
                }
              ]
            }
          },
          {
            "name": "CalibrationC",
            "type": {
              "kind": "struct",
              "fields": [
                {
                  "name": "block",
                  "order": "lsb",
                  "type": { "kind": "list", "marking": { "kind": "fixed_count", "count": 14 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [16] } } }
                }
              ]
            }
          },
          {
            "name": "CalibrationD",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "index", "type": { "kind": "natural", "lengths": [8] } },
                {
                  "name": "block",
                  "order": "lsb",
                  "type": { "kind": "list", "marking": { "kind": "fixed_count", "count": 51 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
                }
              ]
            }
          }
        ]
      }
    },
    "Channel": {
      "doc": "A delta-coded array after a header, its items and steps big-endian.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "channel", "type": { "kind": "natural", "lengths": [8] } },
          {
            "name": "samples",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "unmarked" },
              "delta": { "step": 8 },
              "item": { "name": "0", "order": "msb", "type": { "kind": "natural", "lengths": [16], "signed": true } }
            }
          }
        ]
      }
    },
    "CharSizeHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "payload", "definition": "CharSizeVariant" }
        ]
      }
    },
    "CharSizeVariant": { "definition": "CharSizeVariant" },
    "ChargerStatus": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "charging", "type": { "kind": "bool" } },
          { "name": "battery", "definition": "BatteryLevel" }
        ]
      }
    },
    "ChecksummedChild": {
      "order": "lsb",
      "frame": { "checksum": { "width": 8, "polynomial": "7", "init": "0", "xor_out": "0", "reflect_in": false, "reflect_out": false } },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "b", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "ChecksummedStuffedChildParent": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "head", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "child", "definition": "ChecksummedChild" },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "Chunk": {
      "doc": "A message of records back to back after a header, to its end.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "rewinds", "bits": [0, 4], "type": { "kind": "natural", "flag_bits": 4 } },
          { "name": "fill", "bits": [4, 1], "type": { "kind": "bool" } },
          { "name": "first", "type": { "kind": "natural", "lengths": [32] } },
          {
            "name": "readings",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "definition": "RecordFixtures.Reading" } }
          }
        ]
      }
    },
    "CobsListHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "values",
            "order": "lsb",
            "frame": { "stuffing": { "kind": "cobs" }, "terminator": "00" },
            "type": {
              "kind": "list",
              "marking": { "kind": "terminated", "terminator": "00" },
              "stuffing": { "kind": "cobs" },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } }
            }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "ContainerByte": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "extra", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          {
            "name": "items",
            "bits": [0, 8],
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "flag_count", "bits": 8 }, "item": { "name": "0", "definition": "EncodeFlagIndexedLengthListFixtures.Item" } }
          }
        ]
      }
    },
    "ContainerShort": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "headerByte", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          {
            "name": "items",
            "bits": [0, 16],
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "flag_count", "bits": 16 }, "item": { "name": "0", "definition": "EncodeFlagIndexedLengthListFixtures.Item" } }
          }
        ]
      }
    },
    "ContainerWithSiblingFlag": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "contactPresent", "bits": [16, 2], "nullable": true, "type": { "kind": "bool" } },
          {
            "name": "items",
            "bits": [0, 16],
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "flag_count", "bits": 16 }, "item": { "name": "0", "definition": "EncodeFlagIndexedLengthListFixtures.Item" } }
          }
        ]
      }
    },
    "ContentContainsNull": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "content", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "null_terminated" } } }
        ]
      }
    },
    "ConventionBase": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "base", "bits": [0, 1], "type": { "kind": "natural", "lengths": [8, 16], "signed": true } }
        ]
      }
    },
    "ConventionHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "sealed", "definition": "ConventionSealed" }
        ]
      }
    },
    "ConventionKey": { "definition": "ConventionKey" },
    "ConventionSealed": { "definition": "ConventionSealed" },
    "ConventionStructure": {
      "order": "lsb",
      "frame": { "prefix": "42 aa" },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "base", "bits": [0, 1], "type": { "kind": "natural", "lengths": [8, 16], "signed": true } },
          { "name": "order", "order": "msb", "type": { "kind": "natural", "lengths": [16], "signed": true } },
          { "name": "scaled", "type": { "kind": "scalar", "lengths": [16], "signed": true, "multiplier": 1, "decimal_exponent": -2, "binary_exponent": 0, "offset": 0 } },
          { "name": "entry", "definition": "ConventionEnum" },
          { "name": "wrapped", "bits": [1, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "nested", "definition": "ConventionKey" },
          {
            "name": "nestedList",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "definition": "ConventionKey" } }
          },
          {
            "name": "keyed",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "definition": "ConventionKey" },
              "value": { "name": "1", "bits": [0, 1], "nullable": true, "definition": "ConventionKey" }
            }
          }
        ]
      }
    },
    "ConventionStuffing": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "xor",
            "order": "lsb",
            "frame": { "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "00", "additional": ["aa", "7e"], "key": "10" }, "terminator": "00" },
            "type": {
              "kind": "list",
              "marking": { "kind": "terminated", "terminator": "00" },
              "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "00", "additional": ["aa", "7e"], "key": "10" },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } }
            }
          },
          {
            "name": "slip",
            "frame": { "stuffing": { "kind": "slip", "end": "c1", "escape": "db", "escaped_end": "dc", "escaped_esc": "dd" }, "terminator": "c1" },
            "type": {
              "kind": "text",
              "encoding": "utf8",
              "marking": { "kind": "stuffed", "stuffing": { "kind": "slip", "end": "c1", "escape": "db", "escaped_end": "dc", "escaped_esc": "dd" }, "terminator": "c1" }
            }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "Counter": {
      "doc": "Unsigned 16-bit counts read into Ints, wrapping around from 65535 to 0.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "counts",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "unmarked" }, "delta": { "step": 8 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [16] } } }
          }
        ]
      }
    },
    "DeltaCodedFixtures.Packet": { "definition": "DeltaCodedFixtures.Packet" },
    "DeviceInformation": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "batteryLevel", "definition": "BatteryLevel" },
          { "name": "firmware", "type": { "kind": "natural", "lengths": [16] } }
        ]
      }
    },
    "DoubleStuffedRoot": {
      "order": "lsb",
      "frame": { "prefix": "f1", "postfix": "f2", "stuffing": { "kind": "csafe", "escape": "f3", "mask": "03" } },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "head", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "child", "definition": "StuffChild" }
        ]
      }
    },
    "EightBit": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "percent", "type": { "kind": "range", "lengths": [8], "min": 0.0, "max": 100.0 } }
        ]
      }
    },
    "EmptyMarker": { "definition": "EmptyMarker" },
    "EmptyNestedAfterBooleans": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "flagA", "type": { "kind": "bool" } },
          { "name": "flagB", "type": { "kind": "bool" } },
          { "name": "marker", "definition": "EmptyMarker" },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "Encode40And48BitFixtures.Container": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "40bit", "type": { "kind": "natural", "lengths": [40], "signed": true } },
          { "name": "48bit", "type": { "kind": "natural", "lengths": [48], "signed": true } },
          { "name": "unsigned40", "type": { "kind": "natural", "lengths": [40] } },
          { "name": "unsigned48", "type": { "kind": "natural", "lengths": [48] } },
          { "name": "variableSizing", "bits": [0, 2], "type": { "kind": "natural", "lengths": [32, 40, 48], "signed": true } }
        ]
      }
    },
    "EncodeBooleanFixtures.Container": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "fieldValue", "type": { "kind": "bool" } },
          { "name": "flagValue", "bits": [0, 1], "type": { "kind": "bool" } },
          { "name": "nullableValue", "bits": [1, 1], "nullable": true, "type": { "kind": "bool" } },
          { "name": "inlineValue", "type": { "kind": "bool" } },
          { "name": "inlineNullableValue", "bits": [2, 1], "nullable": true, "type": { "kind": "bool" } }
        ]
      }
    },
    "EncodeByteFixtures.Container": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "defaultLength", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "8bit", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "16bit", "type": { "kind": "natural", "lengths": [16] } },
          { "name": "unsigned", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "nullable", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "nullableUnsigned", "bits": [1, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8] } },
          { "name": "inlineValue", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "nullableInlineValue", "bits": [2, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "inlineUnsignedValue", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "nullableInlineUnsignedValue", "bits": [3, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "EncodeCharFixtures.Container": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "default", "type": { "kind": "char", "encoding": "ascii" } },
          { "name": "utf16", "type": { "kind": "char", "encoding": "utf16" } },
          { "name": "ascii", "type": { "kind": "char", "encoding": "ascii" } },
          { "name": "nullable", "bits": [0, 1], "nullable": true, "type": { "kind": "char", "encoding": "ascii" } },
          { "name": "utf16MostSignificant", "order": "msb", "type": { "kind": "char", "encoding": "utf16" } },
          { "name": "nullableUTF16", "bits": [1, 1], "nullable": true, "type": { "kind": "char", "encoding": "utf16" } }
        ]
      }
    },
    "EncodeDoubleFixtures.Container": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "defaultLength", "type": { "kind": "decimal", "lengths": [64] } },
          { "name": "32bit", "type": { "kind": "decimal", "lengths": [32] } },
          { "name": "64bit", "type": { "kind": "decimal", "lengths": [64] } },
          { "name": "variableSizing", "bits": [0, 1], "type": { "kind": "decimal", "lengths": [32, 64] } },
          { "name": "scalar", "type": { "kind": "scalar", "lengths": [8], "signed": true, "multiplier": 5, "decimal_exponent": 2, "binary_exponent": 3, "offset": 50 } },
          {
            "name": "flexibleScalar",
            "bits": [1, 1],
            "type": { "kind": "scalar", "lengths": [8, 16], "signed": true, "multiplier": 1, "decimal_exponent": 4, "binary_exponent": 0, "offset": 0 }
          },
          { "name": "medFloat16", "type": { "kind": "medfloat", "lengths": [16] } },
          { "name": "medFloat32", "type": { "kind": "medfloat", "lengths": [32] } },
          { "name": "flexibleMedFloat", "bits": [2, 1], "type": { "kind": "medfloat", "lengths": [16, 32] } },
          { "name": "nullable", "bits": [3, 1], "nullable": true, "type": { "kind": "decimal", "lengths": [64] } }
        ]
      }
    },
    "EncodeEnumFieldFixtures.Holder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "value", "definition": "SomeEnum" }
        ]
      }
    },
    "EncodeEnumInFlagsFixtures.Reading": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "contact",
            "bits": [0, 2],
            "type": {
              "kind": "enum",
              "open": false,
              "values": [
                { "name": "NotSupported", "value": 0 },
                { "name": "NotDetected", "value": 1 },
                { "name": "Detected", "value": 2 }
              ]
            }
          },
          { "name": "rate", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "EncodeFlagIndexedLengthListFixtures.Item": { "definition": "EncodeFlagIndexedLengthListFixtures.Item" },
    "EncodeFloatFixtures.Container": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "defaultLength", "type": { "kind": "decimal", "lengths": [32] } },
          { "name": "32bit", "type": { "kind": "decimal", "lengths": [32] } },
          { "name": "64bit", "type": { "kind": "decimal", "lengths": [64] } },
          { "name": "scalar", "type": { "kind": "scalar", "lengths": [8], "signed": true, "multiplier": 3, "decimal_exponent": -5, "binary_exponent": 2, "offset": 10 } },
          {
            "name": "flexibleScalar",
            "bits": [0, 1],
            "type": { "kind": "scalar", "lengths": [8, 16], "signed": true, "multiplier": 1, "decimal_exponent": 4, "binary_exponent": 0, "offset": 0 }
          },
          { "name": "medFloat16", "type": { "kind": "medfloat", "lengths": [16] } },
          { "name": "medFloat32", "type": { "kind": "medfloat", "lengths": [32] } },
          { "name": "nullable", "bits": [1, 1], "nullable": true, "type": { "kind": "decimal", "lengths": [32] } }
        ]
      }
    },
    "EncodeIntegerFixtures.Container": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "defaultLength", "type": { "kind": "natural", "lengths": [32], "signed": true } },
          { "name": "8bit", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "16bit", "type": { "kind": "natural", "lengths": [16], "signed": true } },
          { "name": "24bit", "type": { "kind": "natural", "lengths": [24], "signed": true } },
          { "name": "32bit", "type": { "kind": "natural", "lengths": [32], "signed": true } },
          { "name": "64bit", "type": { "kind": "natural", "lengths": [64] } },
          { "name": "scalar", "type": { "kind": "scalar", "lengths": [8], "signed": true, "multiplier": 1, "decimal_exponent": -2, "binary_exponent": 0, "offset": 0 } },
          { "name": "medFloat16", "type": { "kind": "medfloat", "lengths": [16] } },
          { "name": "medFloat32", "type": { "kind": "medfloat", "lengths": [32] } },
          { "name": "variableSizeLowRange", "bits": [0, 1], "type": { "kind": "natural", "lengths": [16, 32], "signed": true } },
          { "name": "variableSizeHighRange", "bits": [1, 2], "type": { "kind": "natural", "lengths": [16, 24, 32], "signed": true } },
          { "name": "unsigned", "type": { "kind": "natural", "lengths": [32] } },
          { "name": "mostSignificant", "order": "msb", "type": { "kind": "natural", "lengths": [32], "signed": true } },
          { "name": "nullable", "bits": [3, 1], "nullable": true, "type": { "kind": "natural", "lengths": [32], "signed": true } },
          { "name": "nullableVariableSizing", "bits": [4, 3], "nullable": true, "type": { "kind": "natural", "lengths": [8, 16, 24, 32], "signed": true } },
          { "name": "inlineValue", "bits": [7, 2], "type": { "kind": "natural", "lengths": [8, 16, 24, 32], "signed": true } },
          { "name": "nullableInlineValue", "bits": [9, 3], "nullable": true, "type": { "kind": "natural", "lengths": [8, 16, 24], "signed": true } },
          { "name": "inlineUnsignedValue", "bits": [12, 1], "type": { "kind": "natural", "lengths": [8, 16] } },
          { "name": "nullableInlineUnsignedValue", "bits": [13, 3], "nullable": true, "type": { "kind": "natural", "lengths": [8, 16, 24] } }
        ]
      }
    },
    "EncodeListFixtures.Item": { "definition": "EncodeListFixtures.Item" },
    "EncodeLongFixtures.Container": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "defaultLength", "type": { "kind": "natural", "lengths": [64], "signed": true } },
          { "name": "8bit", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "16bit", "type": { "kind": "natural", "lengths": [16], "signed": true } },
          { "name": "24bit", "type": { "kind": "natural", "lengths": [24], "signed": true } },
          { "name": "32bit", "type": { "kind": "natural", "lengths": [32], "signed": true } },
          { "name": "64bit", "type": { "kind": "natural", "lengths": [64], "signed": true } },
          { "name": "scalar", "type": { "kind": "scalar", "lengths": [8], "signed": true, "multiplier": 1, "decimal_exponent": -2, "binary_exponent": 0, "offset": 0 } },
          { "name": "medFloat16", "type": { "kind": "medfloat", "lengths": [16] } },
          { "name": "medFloat32", "type": { "kind": "medfloat", "lengths": [32] } },
          { "name": "variableSizeLowRange", "bits": [0, 1], "type": { "kind": "natural", "lengths": [16, 32], "signed": true } },
          { "name": "variableSizeHighRange", "bits": [1, 2], "type": { "kind": "natural", "lengths": [16, 24, 32], "signed": true } },
          { "name": "variableFullRange", "bits": [3, 3], "type": { "kind": "natural", "lengths": [8, 16, 24, 32, 64], "signed": true } },
          { "name": "variableMedFloat", "bits": [6, 1], "type": { "kind": "medfloat", "lengths": [16, 32] } },
          { "name": "unsigned", "type": { "kind": "natural", "lengths": [64] } },
          { "name": "mostSignificant", "order": "msb", "type": { "kind": "natural", "lengths": [64], "signed": true } },
          { "name": "nullable", "bits": [7, 1], "nullable": true, "type": { "kind": "natural", "lengths": [64], "signed": true } },
          { "name": "nullableVariableSizing", "bits": [8, 3], "nullable": true, "type": { "kind": "natural", "lengths": [16, 24, 32, 64], "signed": true } },
          { "name": "inlineValue", "bits": [11, 1], "type": { "kind": "natural", "lengths": [32, 64], "signed": true } },
          { "name": "nullableInlineValue", "bits": [12, 2], "nullable": true, "type": { "kind": "natural", "lengths": [32, 64], "signed": true } },
          { "name": "unsignedInlineValue", "type": { "kind": "natural", "lengths": [64] } },
          { "name": "nullableUnsignedInlineValue", "bits": [14, 1], "nullable": true, "type": { "kind": "natural", "lengths": [64] } }
        ]
      }
    },
    "EncodeMapFixtures.Value": { "definition": "EncodeMapFixtures.Value" },
    "EncodeNullTerminatedAndOverflowMostSignificantFirstFixtures.Container": {
      "order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "nullTerminated",
            "order": "msb",
            "type": {
              "kind": "map",
              "marking": { "kind": "terminated", "terminator": "00" },
              "key": { "name": "0", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } },
              "value": { "name": "1", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } }
            }
          },
          { "name": "overflow", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix_overflow", "sentinel": "ff" } } }
        ]
      }
    },
    "EncodePresentWhenAllSetFixtures.Container": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "b", "bits": [1, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "c", "nullable": true, "present_when": [0, 1], "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "EncodePresentWhenAllSetIsLossyWhenInconsistentWithItsFlagsFixtures.Container": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "b", "bits": [1, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "c", "nullable": true, "present_when": [0, 1], "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "EncodeRangeFixtures.Temperature": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "celsius", "type": { "kind": "range", "lengths": [8], "min": -40.0, "max": 85.0 } }
        ]
      }
    },
    "EncodeScientificValueClassFieldFixtures.Reading": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "energy", "type": { "kind": "natural", "lengths": [16] } }
        ]
      }
    },
    "EncodeShortFixtures.Container": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "defaultLength", "type": { "kind": "natural", "lengths": [16], "signed": true } },
          { "name": "8bit", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "16bit", "type": { "kind": "natural", "lengths": [16], "signed": true } },
          { "name": "24bit", "type": { "kind": "natural", "lengths": [24] } },
          { "name": "scalar", "type": { "kind": "scalar", "lengths": [8], "signed": true, "multiplier": 1, "decimal_exponent": -2, "binary_exponent": 0, "offset": 0 } },
          { "name": "medFloat16", "type": { "kind": "medfloat", "lengths": [16] } },
          { "name": "variableSizeRange", "bits": [0, 1], "type": { "kind": "natural", "lengths": [8, 16], "signed": true } },
          { "name": "unsigned", "type": { "kind": "natural", "lengths": [16] } },
          { "name": "mostSignificant", "order": "msb", "type": { "kind": "natural", "lengths": [16], "signed": true } },
          { "name": "nullable", "bits": [1, 1], "nullable": true, "type": { "kind": "natural", "lengths": [16], "signed": true } },
          { "name": "nullableVariableSizing", "bits": [2, 2], "nullable": true, "type": { "kind": "natural", "lengths": [8, 16], "signed": true } },
          { "name": "inlineValue", "bits": [4, 1], "type": { "kind": "natural", "lengths": [8, 16], "signed": true } },
          { "name": "nullableInlineValue", "bits": [5, 2], "nullable": true, "type": { "kind": "natural", "lengths": [8, 16], "signed": true } },
          { "name": "inlineUnsignedValue", "bits": [7, 1], "type": { "kind": "natural", "lengths": [8, 16] } },
          { "name": "nullableInlineUnsignedValue", "bits": [8, 2], "nullable": true, "type": { "kind": "natural", "lengths": [8, 16] } }
        ]
      }
    },
    "EncodeStringFixtures.Container": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "default", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } },
          { "name": "utf8", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } },
          { "name": "utf16", "type": { "kind": "text", "encoding": "utf16", "marking": { "kind": "prefix8" } } },
          { "name": "ascii", "type": { "kind": "text", "encoding": "ascii", "marking": { "kind": "prefix8" } } },
          { "name": "nullable", "bits": [0, 1], "nullable": true, "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } },
          { "name": "nullableUTF16", "bits": [1, 1], "nullable": true, "type": { "kind": "text", "encoding": "utf16", "marking": { "kind": "prefix8" } } },
          { "name": "nullTerminated", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "null_terminated" } } },
          { "name": "lengthPrefix", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix_overflow", "sentinel": "ff" } } },
          { "name": "unsized", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "unmarked" } } }
        ]
      }
    },
    "EncodeWithChecksumFixtures.WithChecksum": {
      "order": "lsb",
      "frame": { "prefix": "19", "postfix": "45", "checksum": { "width": 16, "polynomial": "8005", "init": "0", "xor_out": "0", "reflect_in": true, "reflect_out": true } },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "index", "type": { "kind": "natural", "lengths": [32], "signed": true } },
          { "name": "content", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } }
        ]
      }
    },
    "EncodeWithChecksumMostSignificantFirstFixtures.WithChecksum": {
      "order": "msb",
      "frame": { "prefix": "19", "postfix": "45", "checksum": { "width": 16, "polynomial": "8005", "init": "0", "xor_out": "0", "reflect_in": true, "reflect_out": true } },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "index", "type": { "kind": "natural", "lengths": [32], "signed": true } },
          { "name": "content", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } }
        ]
      }
    },
    "Entry": {
      "doc": "A log line: a short name, a few readings, and whatever bytes follow, each bounded for a reader with fixed buffers.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "name", "max_length": 8, "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } },
          {
            "name": "readings",
            "order": "lsb",
            "max_length": 4,
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [16] } } }
          },
          {
            "name": "tags",
            "order": "lsb",
            "max_length": 3,
            "type": { "kind": "list", "marking": { "kind": "terminated", "terminator": "00" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          },
          {
            "name": "payload",
            "order": "lsb",
            "max_length": 16,
            "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          }
        ]
      }
    },
    "FixedCountFixtures.Record": {
      "doc": "A sensor record: raw register blocks of a fixed size before, between and after other fields.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "valid", "bits": [0, 1], "type": { "kind": "bool" } },
          {
            "name": "header",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "fixed_count", "count": 2 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [16] } } }
          },
          {
            "name": "coefficients",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "fixed_count", "count": 21 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          },
          { "name": "sequence", "type": { "kind": "natural", "lengths": [8] } },
          {
            "name": "trims",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "fixed_count", "count": 3 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [16], "signed": true } } }
          },
          {
            "name": "tail",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "fixed_count", "count": 4 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          }
        ]
      }
    },
    "FlagEnumSizeHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "payload", "definition": "FlagEnumSizeVariant" }
        ]
      }
    },
    "FlagEnumSizeVariant": { "definition": "FlagEnumSizeVariant" },
    "Flagged": {
      "doc": "Samples after a body Boolean, which starts a byte the samples do not share.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "calibrated", "type": { "kind": "bool" } },
          {
            "name": "samples",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "unmarked" },
              "delta": { "step": 8 },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [16], "signed": true } }
            }
          }
        ]
      }
    },
    "Followed": {
      "doc": "A record bounds what it holds, so fields can follow one.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "reading", "definition": "RecordFixtures.Reading" },
          { "name": "maybe", "bits": [0, 1], "nullable": true, "definition": "RecordFixtures.Reading" },
          { "name": "after", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "Frame": {
      "order": "lsb",
      "value_order": "msb",
      "type": {
        "kind": "sealed",
        "discriminators": { "Payload": "01 00 04" },
        "options": [
          {
            "name": "Payload",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "a", "type": { "kind": "natural", "lengths": [16] } },
                { "name": "b", "type": { "kind": "natural", "lengths": [16] } }
              ]
            }
          }
        ]
      }
    },
    "FramedChecksumItem": { "definition": "FramedChecksumItem" },
    "FramedChecksumItemListHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "items",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "definition": "FramedChecksumItem" } }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "FramedChild": {
      "order": "lsb",
      "frame": { "prefix": "aa", "postfix": "bb" },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "b", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "FramedFlagHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "wrapped",
            "bits": [0, 2],
            "frame": { "prefix": "77", "postfix": "88" },
            "type": {
              "kind": "enum",
              "open": false,
              "values": [
                { "name": "OFF", "value": 0 },
                { "name": "LOW", "value": 1 },
                { "name": "HIGH", "value": 2 }
              ]
            }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "FramedFollowed": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "record", "definition": "RecordFixtures.Framed" },
          { "name": "after", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "FramedStream": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "records",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "definition": "RecordFixtures.Framed" } }
          }
        ]
      }
    },
    "FramedStuffedChildParent": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "head", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "child", "definition": "FramedChild" },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "FramedStuffedValueClassField": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "child", "definition": "TwoBytes" },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "FramedWideSizeHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "wrapped", "bits": [0, 1], "frame": { "prefix": "66", "postfix": "99" }, "type": { "kind": "natural", "lengths": [8, 64], "signed": true } },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "HandWrittenOptionFixtures.Command": { "definition": "HandWrittenOptionFixtures.Command" },
    "HandWrittenOptionFixtures.Connection": {
      "doc": "[OpenEnumFixtures.Connection] of the enumerations above, written as the same bytes.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "profile", "definition": "HandWrittenOptionFixtures.Profile" },
          { "name": "command", "definition": "HandWrittenOptionFixtures.Command" },
          { "name": "channel", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "fallback", "bits": [0, 1], "nullable": true, "definition": "HandWrittenOptionFixtures.Profile" }
        ]
      }
    },
    "HandWrittenOptionFixtures.Mode": { "definition": "HandWrittenOptionFixtures.Mode" },
    "HandWrittenOptionFixtures.Profile": { "definition": "HandWrittenOptionFixtures.Profile" },
    "HandWrittenOptionFixtures.Record": { "definition": "HandWrittenOptionFixtures.Record" },
    "HeartRate": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "heartRate", "bits": [0, 1], "type": { "kind": "natural", "lengths": [8, 16] } },
          { "name": "contactSupported", "bits": [2, 1], "type": { "kind": "bool" } },
          { "name": "contactDetected", "bits": [1, 1], "type": { "kind": "bool" } },
          { "name": "energyExpended", "bits": [3, 1], "nullable": true, "type": { "kind": "natural", "lengths": [16] } },
          {
            "name": "rrIntervals",
            "bits": [4, 1],
            "order": "lsb",
            "nullable": true,
            "type": {
              "kind": "list",
              "marking": { "kind": "unmarked" },
              "null_if_empty": true,
              "item": { "name": "0", "type": { "kind": "scalar", "lengths": [16], "signed": true, "multiplier": 1, "decimal_exponent": 0, "binary_exponent": 10, "offset": 0 } }
            }
          }
        ]
      }
    },
    "History": {
      "doc": "The options of every reading in a log, one word each.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "options", "definition": "ReadingOptions" },
          {
            "name": "entries",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "definition": "ReadingOptions" } }
          }
        ]
      }
    },
    "Info": { "definition": "Info" },
    "Infos": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "count", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "infos", "order": "lsb", "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "definition": "Info" } } }
        ]
      }
    },
    "Key": { "definition": "Key" },
    "KeyNullTerminatedMapContainer": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "map",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "null_terminated" } } },
              "value": { "name": "1", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } }
            }
          }
        ]
      }
    },
    "Label": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "id", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "text", "max_length": 6, "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "null_terminated" } } }
        ]
      }
    },
    "Latin1Fixtures.Container": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "prefixed", "type": { "kind": "text", "encoding": "iso_8859_1", "marking": { "kind": "prefix8" } } },
          { "name": "terminated", "type": { "kind": "text", "encoding": "iso_8859_1", "marking": { "kind": "null_terminated" } } },
          { "name": "fixed", "type": { "kind": "text", "encoding": "iso_8859_1", "marking": { "kind": "fixed", "length": 2 } } },
          {
            "name": "stuffed",
            "frame": { "stuffing": { "kind": "cobs" }, "terminator": "00" },
            "type": { "kind": "text", "encoding": "iso_8859_1", "marking": { "kind": "stuffed", "stuffing": { "kind": "cobs" }, "terminator": "00" } }
          },
          { "name": "nullable", "bits": [0, 1], "nullable": true, "type": { "kind": "text", "encoding": "iso_8859_1", "marking": { "kind": "prefix8" } } },
""",
    """          { "name": "letter", "type": { "kind": "char", "encoding": "iso_8859_1" } },
          { "name": "unsized", "type": { "kind": "text", "encoding": "iso_8859_1", "marking": { "kind": "unmarked" } } }
        ]
      }
    },
    "Level1": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "head", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "mid", "definition": "Level2" },
          { "name": "t1", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "Level2": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "inner", "definition": "Level3" },
          { "name": "t2", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "Level3": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "v", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "Limits": {
      "doc": "A layout, a collection and a string in the tail.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "id", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "span", "trailing": true, "definition": "Span" },
          {
            "name": "points",
            "order": "lsb",
            "trailing": true,
            "type": { "kind": "list", "marking": { "kind": "fixed_count", "count": 2 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [16], "signed": true } } }
          },
          { "name": "label", "trailing": true, "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } }
        ]
      }
    },
    "ListChild": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "values",
            "order": "lsb",
            "frame": { "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "00", "additional": [], "key": "20" }, "terminator": "00" },
            "type": {
              "kind": "list",
              "marking": { "kind": "terminated", "terminator": "00" },
              "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "00", "additional": [], "key": "20" },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } }
            }
          },
          { "name": "tag", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "ListContainer": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "default",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "definition": "EncodeListFixtures.Item" } }
          },
          {
            "name": "shortSized",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [16] }, "item": { "name": "0", "definition": "EncodeListFixtures.Item" } }
          },
          {
            "name": "flexibleSized",
            "bits": [0, 1],
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8, 16] }, "item": { "name": "0", "definition": "EncodeListFixtures.Item" } }
          },
          {
            "name": "lengthPrefix",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "prefix_overflow", "sentinel": "ff" }, "item": { "name": "0", "definition": "EncodeListFixtures.Item" } }
          },
          {
            "name": "nullIfEmpty",
            "bits": [1, 1],
            "order": "lsb",
            "nullable": true,
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "null_if_empty": true, "item": { "name": "0", "definition": "EncodeListFixtures.Item" } }
          },
          {
            "name": "nullTerminated",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "terminated", "terminator": "00" }, "item": { "name": "0", "definition": "EncodeListFixtures.Item" } }
          },
          {
            "name": "unsized",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "definition": "EncodeListFixtures.Item" } }
          }
        ]
      }
    },
    "LongByteLengthList": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "items",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "prefix8" }, "item": { "name": "0", "definition": "LongByteLengthListItem" } }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "LongByteLengthListItem": { "definition": "LongByteLengthListItem" },
    "LongByteLengthString": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "s", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "LongWideSelection16Bit": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "v", "bits": [0, 1], "type": { "kind": "natural", "lengths": [16, 64], "signed": true } }
        ]
      }
    },
    "LongWideSelection8Bit": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "v", "bits": [0, 1], "type": { "kind": "natural", "lengths": [8, 64], "signed": true } }
        ]
      }
    },
    "Machine": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "mode", "definition": "HandWrittenOptionFixtures.Mode" },
          { "name": "next", "bits": [0, 1], "nullable": true, "definition": "HandWrittenOptionFixtures.Mode" },
          {
            "name": "records",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "definition": "HandWrittenOptionFixtures.Record" } }
          }
        ]
      }
    },
    "MapContainer": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "default",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "definition": "Key" },
              "value": { "name": "1", "definition": "EncodeMapFixtures.Value" }
            }
          },
          {
            "name": "shortSized",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [16] },
              "key": { "name": "0", "definition": "Key" },
              "value": { "name": "1", "definition": "EncodeMapFixtures.Value" }
            }
          },
          {
            "name": "flexibleSized",
            "bits": [0, 1],
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8, 16] },
              "key": { "name": "0", "definition": "Key" },
              "value": { "name": "1", "definition": "EncodeMapFixtures.Value" }
            }
          },
          {
            "name": "lengthPrefix",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "prefix_overflow", "sentinel": "ff" },
              "key": { "name": "0", "definition": "Key" },
              "value": { "name": "1", "definition": "EncodeMapFixtures.Value" }
            }
          },
          {
            "name": "nullIfEmpty",
            "bits": [1, 1],
            "order": "lsb",
            "nullable": true,
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "null_if_empty": true,
              "key": { "name": "0", "definition": "Key" },
              "value": { "name": "1", "definition": "EncodeMapFixtures.Value" }
            }
          },
          {
            "name": "nullTerminated",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "terminated", "terminator": "00" },
              "key": { "name": "0", "definition": "Key" },
              "value": { "name": "1", "definition": "EncodeMapFixtures.Value" }
            }
          },
          {
            "name": "unsized",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "unmarked" },
              "key": { "name": "0", "definition": "Key" },
              "value": { "name": "1", "definition": "EncodeMapFixtures.Value" }
            }
          }
        ]
      }
    },
    "Marked": {
      "doc": "Samples with a marker after them that encodes only while absent, as nothing marks where the samples end.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "samples",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "unmarked" },
              "delta": { "step": 8 },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [16], "signed": true } }
            }
          },
          { "name": "marker", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "Measurement": {
      "doc": "A measurement whose header holds its presence bit, its size selector and the count of its readings besides the bits it knows.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "active", "bits": [0, 1], "type": { "kind": "bool" } },
          { "name": "note", "bits": [1, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8] } },
          { "name": "level", "bits": [2, 1], "type": { "kind": "natural", "lengths": [8, 16], "signed": true } },
          { "name": "other", "type": { "kind": "other_flags", "definition": "u16" } },
          {
            "name": "readings",
            "bits": [8, 8],
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "flag_count", "bits": 8 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          },
          { "name": "tail", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "Message": {
      "doc": "Two-byte types and a 16-bit big-endian length, framed with a prefix and a checksum.",
      "order": "lsb",
      "value_order": "msb",
      "frame": { "prefix": "7e", "checksum": { "width": 8, "polynomial": "7", "init": "0", "xor_out": "0", "reflect_in": false, "reflect_out": false } },
      "type": {
        "kind": "sealed",
        "length_prefix": "prefix16",
        "fallback": "RecordFixtures.Message.Other",
        "discriminators": { "RecordFixtures.Message.Value": "01 00" },
        "options": [
          {
            "name": "RecordFixtures.Message.Other",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "type", "type": { "kind": "discriminator", "lengths": [16] } },
                {
                  "name": "rest",
                  "order": "lsb",
                  "value_order": "msb",
                  "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
                }
              ]
            }
          },
          {
            "name": "RecordFixtures.Message.Value",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "value", "type": { "kind": "natural", "lengths": [16], "signed": true } }
              ]
            }
          }
        ]
      }
    },
    "MixedSizeSealed": {
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "size_dispatch": { "4": "FixedMixed" },
        "size_fallback": "VariableMixed",
        "discriminators": {
          "FixedMixed": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 46 69 78 65 64 4d 69 78 65 64",
          "VariableMixed": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 56 61 72 69 61 62 6c 65 4d 69 78 65 64"
        },
        "options": [
          {
            "name": "FixedMixed",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "value", "type": { "kind": "natural", "lengths": [32] } }
              ]
            }
          },
          {
            "name": "VariableMixed",
            "type": {
              "kind": "struct",
              "fields": [
                {
                  "name": "items",
                  "order": "lsb",
                  "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
                }
              ]
            }
          }
        ]
      }
    },
    "MsbCollectionFrame": {
      "order": "lsb",
      "value_order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "items",
            "order": "lsb",
            "value_order": "msb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          },
          {
            "name": "pairs",
            "order": "lsb",
            "value_order": "msb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "type": { "kind": "natural", "lengths": [8], "signed": true } },
              "value": { "name": "1", "type": { "kind": "natural", "lengths": [8], "signed": true } }
            }
          }
        ]
      }
    },
    "MsbFloatFrame": {
      "order": "lsb",
      "value_order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "decimal", "lengths": [32] } },
          { "name": "b", "type": { "kind": "decimal", "lengths": [64] } }
        ]
      }
    },
    "MsbOverflowListExcluded": {
      "order": "lsb",
      "value_order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "items",
            "order": "lsb",
            "value_order": "msb",
            "type": { "kind": "list", "marking": { "kind": "prefix_overflow", "sentinel": "ff" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          }
        ]
      }
    },
    "MsbOverflowListIncluded": {
      "order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "items",
            "order": "msb",
            "type": { "kind": "list", "marking": { "kind": "prefix_overflow", "sentinel": "ff" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          }
        ]
      }
    },
    "MsbSizedListExcluded": {
      "order": "lsb",
      "value_order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "items",
            "order": "lsb",
            "value_order": "msb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [16] }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          }
        ]
      }
    },
    "MsbSizedListIncluded": {
      "order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "items",
            "order": "msb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [16] }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          }
        ]
      }
    },
    "MsbStringFrame": {
      "order": "lsb",
      "value_order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "prefixed", "order": "lsb", "value_order": "msb", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } },
          { "name": "terminated", "order": "lsb", "value_order": "msb", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "null_terminated" } } }
        ]
      }
    },
    "MultiByteEnumDiscriminatorFixtures.Frame": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "op", "definition": "OpCode" }
        ]
      }
    },
    "NestedChecksumFixtures.Inner": { "definition": "NestedChecksumFixtures.Inner" },
    "NestedChecksumFixtures.Outer": {
      "order": "lsb",
      "frame": { "postfix": "7f", "checksum": { "width": 16, "polynomial": "1021", "init": "ffff", "xor_out": "0", "reflect_in": false, "reflect_out": false } },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "inner", "definition": "NestedChecksumFixtures.Inner" },
          { "name": "last", "type": { "kind": "natural", "lengths": [32], "signed": true } }
        ]
      }
    },
    "NestedFlagHeader": { "definition": "NestedFlagHeader" },
    "NestedLeadingBoolean": { "definition": "NestedLeadingBoolean" },
    "Nibble": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "value", "bits": [0, 4], "type": { "kind": "natural", "flag_bits": 4 } }
        ]
      }
    },
    "NullTerminatedList": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "list",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "terminated", "terminator": "00" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          }
        ]
      }
    },
    "NullTerminatedMap": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "map",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "terminated", "terminator": "00" },
              "key": { "name": "0", "type": { "kind": "natural", "lengths": [8], "signed": true } },
              "value": { "name": "1", "type": { "kind": "natural", "lengths": [8], "signed": true } }
            }
          }
        ]
      }
    },
    "NullableItemListHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "items",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "bits": [0, 1], "nullable": true, "definition": "NullableItemPoint" } }
          }
        ]
      }
    },
    "NullableItemPoint": { "definition": "NullableItemPoint" },
    "NullableListItem": { "definition": "NullableListItem" },
    "NullableListNoNullIfEmpty": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "items",
            "bits": [0, 1],
            "order": "lsb",
            "nullable": true,
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "definition": "NullableListItem" } }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "NullableSizedUByte": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "b", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [16] } },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "NullableSizedUByteNonNull": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "b", "type": { "kind": "natural", "lengths": [16] } },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "NullableWideUInt": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "v", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [64] } },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "NullableWideUIntList": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "items",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "count", "lengths": [8] },
              "item": { "name": "0", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [64] } }
            }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "NullableWideUIntListNonNull": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "items",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [64] } } }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "NullableWideUIntNonNull": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "v", "type": { "kind": "natural", "lengths": [64] } },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "NullableWrappedFramedHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "wrapped",
            "bits": [0, 1],
            "nullable": true,
            "frame": { "prefix": "55", "postfix": "aa" },
            "type": { "kind": "natural", "lengths": [8], "signed": true }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "NullableWrappedHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "wrapped", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "NumericListContainer": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "intList",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8], "signed": true } } }
          },
          {
            "name": "variableSizedIntList",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "count", "lengths": [8] },
              "item": { "name": "0", "bits": [0, 1], "type": { "kind": "natural", "lengths": [8, 16], "signed": true } }
            }
          },
          {
            "name": "nullableList",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "count", "lengths": [8] },
              "item": { "name": "0", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [32], "signed": true } }
            }
          },
          {
            "name": "nullIfEmptyList",
            "bits": [0, 1],
            "order": "lsb",
            "nullable": true,
            "type": {
              "kind": "list",
              "marking": { "kind": "count", "lengths": [8] },
              "null_if_empty": true,
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [32], "signed": true } }
            }
          },
          {
            "name": "scalarList",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "count", "lengths": [8] },
              "item": { "name": "0", "type": { "kind": "scalar", "lengths": [8], "signed": true, "multiplier": 1, "decimal_exponent": 4, "binary_exponent": 0, "offset": 0 } }
            }
          },
          {
            "name": "medFloatList",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "type": { "kind": "medfloat", "lengths": [16] } } }
          },
          {
            "name": "mostSignificant",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "count", "lengths": [8] },
              "item": { "name": "0", "order": "msb", "type": { "kind": "natural", "lengths": [16], "signed": true } }
            }
          },
          {
            "name": "unsignedList",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          },
          {
            "name": "inlineList",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "count", "lengths": [8] },
              "item": { "name": "0", "bits": [0, 1], "type": { "kind": "natural", "lengths": [8, 16], "signed": true } }
            }
          }
        ]
      }
    },
    "NumericMapContainer": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "fixedMap",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "type": { "kind": "natural", "lengths": [8], "signed": true } },
              "value": { "name": "1", "type": { "kind": "natural", "lengths": [24], "signed": true } }
            }
          },
          {
            "name": "variableSizedMap",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "bits": [0, 1], "type": { "kind": "natural", "lengths": [8, 16], "signed": true } },
              "value": { "name": "1", "bits": [0, 1], "type": { "kind": "natural", "lengths": [24, 32], "signed": true } }
            }
          },
          {
            "name": "nullableMap",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [16], "signed": true } },
              "value": { "name": "1", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [32], "signed": true } }
            }
          },
          {
            "name": "scalarMap",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "type": { "kind": "scalar", "lengths": [8], "signed": true, "multiplier": 1, "decimal_exponent": 2, "binary_exponent": 0, "offset": 0 } },
              "value": { "name": "1", "type": { "kind": "scalar", "lengths": [24], "signed": true, "multiplier": 1, "decimal_exponent": 3, "binary_exponent": 0, "offset": 0 } }
            }
          },
          {
            "name": "medFloatList",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "type": { "kind": "medfloat", "lengths": [16] } },
              "value": { "name": "1", "type": { "kind": "medfloat", "lengths": [32] } }
            }
          },
          {
            "name": "mostSignificant",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "order": "msb", "type": { "kind": "natural", "lengths": [16], "signed": true } },
              "value": { "name": "1", "order": "msb", "type": { "kind": "natural", "lengths": [32], "signed": true } }
            }
          },
          {
            "name": "unsignedMap",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "type": { "kind": "natural", "lengths": [16] } },
              "value": { "name": "1", "type": { "kind": "natural", "lengths": [32] } }
            }
          },
          {
            "name": "inlineMap",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "bits": [0, 1], "type": { "kind": "natural", "lengths": [8, 16], "signed": true } },
              "value": { "name": "1", "type": { "kind": "natural", "lengths": [32], "signed": true } }
            }
          }
        ]
      }
    },
    "Object": { "order": "lsb", "frame": { "prefix": "22 44", "postfix": "33" }, "type": { "kind": "struct", "fields": [] } },
    "OffsetOrdinalPacket": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "value", "definition": "OffsetOrdinal" }
        ]
      }
    },
    "OnlyContact": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "contact",
            "bits": [0, 2],
            "type": {
              "kind": "enum",
              "open": false,
              "values": [
                { "name": "NotSupported", "value": 0 },
                { "name": "NotDetected", "value": 1 },
                { "name": "Detected", "value": 2 }
              ]
            }
          }
        ]
      }
    },
    "OpenEnumFixtures.Connection": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "profile", "definition": "OpenEnumFixtures.Profile" },
          { "name": "command", "definition": "OpenEnumFixtures.Command" },
          { "name": "channel", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "fallback", "bits": [0, 1], "nullable": true, "definition": "OpenEnumFixtures.Profile" }
        ]
      }
    },
    "OpenEnumFixtures.Mode": { "definition": "OpenEnumFixtures.Mode" },
    "Optional": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "values",
            "bits": [0, 1],
            "order": "lsb",
            "nullable": true,
            "type": { "kind": "list", "marking": { "kind": "fixed_count", "count": 2 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          },
          { "name": "after", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "OptionalAfterUnsized": {
      "doc": "An unsized list with a property after it that encodes only while absent, which both backends check per value.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "list",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          },
          { "name": "otherContent", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "OptionalContact": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "contact",
            "bits": [0, 3],
            "nullable": true,
            "type": {
              "kind": "enum",
              "open": false,
              "values": [
                { "name": "NotSupported", "value": 0 },
                { "name": "NotDetected", "value": 1 },
                { "name": "Detected", "value": 2 }
              ]
            }
          }
        ]
      }
    },
    "OrdinalFieldPacket": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "code", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "state", "definition": "TriStateOrdinal" }
        ]
      }
    },
    "Packed": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "nibble", "bits": [0, 4], "type": { "kind": "natural", "flag_bits": 4 } },
          { "name": "wide", "bits": [4, 12], "type": { "kind": "natural", "flag_bits": 12, "signed": true } }
        ]
      }
    },
    "Packet": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "id", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "code", "definition": "ResponseCode" }
        ]
      }
    },
    "ParentBooleansThenNestedFlagHeader": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "boolA", "type": { "kind": "bool" } },
          { "name": "boolB", "type": { "kind": "bool" } },
          { "name": "nested", "definition": "NestedFlagHeader" },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "ParentBooleansThenNestedLeadingBoolean": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "boolA", "type": { "kind": "bool" } },
          { "name": "boolB", "type": { "kind": "bool" } },
          { "name": "nested", "definition": "NestedLeadingBoolean" },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "PartsDevice": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "charge", "definition": "BatteryCharge" },
          { "name": "firmware", "type": { "kind": "natural", "lengths": [16] } },
          { "name": "reading", "definition": "SensorReading#2" },
          {
            "name": "readings",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "definition": "SensorReading#2" } }
          },
          { "name": "event", "bits": [0, 1], "nullable": true, "definition": "SensorEvent" }
        ]
      }
    },
    "PlainParentStuffedChild": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "head", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "child", "definition": "StuffChild" },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "PlainTerminatedList": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "values",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "terminated", "terminator": "0a" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "PlainTerminatedString": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "line", "type": { "kind": "text", "encoding": "ascii", "marking": { "kind": "terminated", "terminator": "0a" } } },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "ReadingOptions": { "definition": "ReadingOptions" },
    "RecordFixtures.Command": {
      "doc": "A fallback without a length, reading the arguments of any other command to the end.",
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "fallback": "Unsupported",
        "discriminators": { "Start": "01" },
        "options": [
          {
            "name": "Start",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "profile", "type": { "kind": "natural", "lengths": [8], "signed": true } }
              ]
            }
          },
          {
            "name": "Unsupported",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "code", "type": { "kind": "discriminator", "lengths": [8] } },
                {
                  "name": "arguments",
                  "order": "lsb",
                  "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
                }
              ]
            }
          }
        ]
      }
    },
    "RecordFixtures.Framed": { "definition": "RecordFixtures.Framed" },
    "RecordFixtures.Reading": { "definition": "RecordFixtures.Reading" },
    "ReservedAfterNullable": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "v", "bits": [0, 1], "nullable": true, "reserved": [0, 2], "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "ReservedAfterUnsigned": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "v", "reserved": [0, 2], "type": { "kind": "natural", "lengths": [8] } },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "ReservedAfterValueClass": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "wrapped", "reserved": [0, 2], "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "ReservedBytesAfterFixtures.Packet": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "b", "reserved": [0, 2], "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "ReservedBytesBeforeAndAfterFixtures.Packet": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [16] } },
          { "name": "b", "reserved": [2, 2], "type": { "kind": "natural", "lengths": [16] } }
        ]
      }
    },
    "ReservedBytesBeforeFixtures.Packet": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "b", "reserved": [2, 0], "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "ReservedBytesDecodeIgnoresContentFixtures.Packet": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "b", "reserved": [1, 1], "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "ReservedBytesMultipleFieldsFixtures.Packet": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "x", "reserved": [0, 1], "type": { "kind": "natural", "lengths": [8] } },
          { "name": "y", "reserved": [1, 2], "type": { "kind": "natural", "lengths": [8] } },
          { "name": "z", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "ReservedPayload": {
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "size_dispatch": { "5": "Long5", "3": "Short3" },
        "discriminators": {
          "Long5": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 4c 6f 6e 67 35",
          "Short3": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 53 68 6f 72 74 33"
        },
        "options": [
          {
            "name": "Long5",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "value", "reserved": [0, 4], "type": { "kind": "natural", "lengths": [8] } }
              ]
            }
          },
          {
            "name": "Short3",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "value", "reserved": [0, 2], "type": { "kind": "natural", "lengths": [8] } }
              ]
            }
          }
        ]
      }
    },
    "Sample": { "definition": "Sample" },
    "Samples": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "samples",
            "order": "lsb",
            "max_length": 5,
            "type": {
              "kind": "list",
              "marking": { "kind": "unmarked" },
              "delta": { "step": 8 },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [16], "signed": true } }
            }
          }
        ]
      }
    },
    "Session": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "mode", "definition": "OpenEnumFixtures.Mode" },
          { "name": "level", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "Signed": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "value", "bits": [0, 12], "type": { "kind": "natural", "flag_bits": 12, "signed": true } }
        ]
      }
    },
    "SixteenBit": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "percent", "type": { "kind": "range", "lengths": [16], "min": 0.0, "max": 100.0 } }
        ]
      }
    },
    "SizeDispatchedPayload": { "definition": "SizeDispatchedPayload" },
    "SizePolymorphicWithChecksum": {
      "order": "lsb",
      "frame": { "prefix": "11", "postfix": "22", "checksum": { "width": 16, "polynomial": "8005", "init": "0", "xor_out": "0", "reflect_in": true, "reflect_out": true } },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "payload", "definition": "SizeDispatchedPayload" }
        ]
      }
    },
    "SlipCustomDelimiterReplacesTerminatorFixtures.Holder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "values",
            "order": "lsb",
            "frame": { "stuffing": { "kind": "slip", "end": "7e", "escape": "db", "escaped_end": "dc", "escaped_esc": "dd" }, "terminator": "7e" },
            "type": {
              "kind": "list",
              "marking": { "kind": "terminated", "terminator": "7e" },
              "stuffing": { "kind": "slip", "end": "7e", "escape": "db", "escaped_end": "dc", "escaped_esc": "dd" },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } }
            }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "SlipListHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "values",
            "order": "lsb",
            "frame": { "stuffing": { "kind": "slip", "end": "c0", "escape": "db", "escaped_end": "dc", "escaped_esc": "dd" }, "terminator": "c0" },
            "type": {
              "kind": "list",
              "marking": { "kind": "terminated", "terminator": "c0" },
              "stuffing": { "kind": "slip", "end": "c0", "escape": "db", "escaped_end": "dc", "escaped_esc": "dd" },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } }
            }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "SomeSealedClass": {
      "order": "lsb",
      "frame": { "prefix": "11 55", "postfix": "66 aa" },
      "type": {
        "kind": "sealed",
        "discriminators": { "A": "01", "B": "02" },
        "options": [
          {
            "name": "A",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "a", "type": { "kind": "natural", "lengths": [32], "signed": true } }
              ]
            }
          },
          {
            "name": "B",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "b", "type": { "kind": "scalar", "lengths": [32], "signed": true, "multiplier": 1, "decimal_exponent": -2, "binary_exponent": 0, "offset": 0 } }
              ]
            }
          }
        ]
      }
    },
    "Span": { "definition": "Span" },
    "StatePacket": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "state", "definition": "State" }
        ]
      }
    },
    "StatusFrame": {
      "order": "lsb",
      "value_order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "status", "definition": "Status" }
        ]
      }
    },
    "Stream": {
      "doc": "A message of packets back to back after a sequence number, to its end.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "sequence", "type": { "kind": "natural", "lengths": [16] } },
          {
            "name": "packets",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "definition": "DeltaCodedFixtures.Packet" } }
          }
        ]
      }
    },
    "StringListContainer": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "utf8List",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "count", "lengths": [8] },
              "item": { "name": "0", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } }
            }
          },
          {
            "name": "utf16List",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "count", "lengths": [8] },
              "item": { "name": "0", "type": { "kind": "text", "encoding": "utf16", "marking": { "kind": "prefix8" } } }
            }
          },
          {
            "name": "asciiList",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "count", "lengths": [8] },
              "item": { "name": "0", "type": { "kind": "text", "encoding": "ascii", "marking": { "kind": "prefix8" } } }
            }
          },
          {
            "name": "lengthPrefixList",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "count", "lengths": [8] },
              "item": { "name": "0", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix_overflow", "sentinel": "ff" } } }
            }
          },
          {
            "name": "nullTerminatedList",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "count", "lengths": [8] },
              "item": { "name": "0", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "null_terminated" } } }
            }
          },
          {
            "name": "nullableList",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "count", "lengths": [8] },
              "item": { "name": "0", "bits": [0, 1], "nullable": true, "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } }
            }
          }
        ]
      }
    },
    "StringMapContainer": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "utf8Map",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "type": { "kind": "char", "encoding": "ascii" } },
              "value": { "name": "1", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } }
            }
          },
          {
            "name": "utf16Map",
            "order": "lsb",
            "type": {
              "kind": "map",
""",
    """              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "type": { "kind": "char", "encoding": "utf16" } },
              "value": { "name": "1", "type": { "kind": "text", "encoding": "utf16", "marking": { "kind": "prefix8" } } }
            }
          },
          {
            "name": "asciiMap",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "type": { "kind": "char", "encoding": "ascii" } },
              "value": { "name": "1", "type": { "kind": "text", "encoding": "ascii", "marking": { "kind": "prefix8" } } }
            }
          },
          {
            "name": "lengthPrefixMap",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix16" } } },
              "value": { "name": "1", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix_overflow", "sentinel": "ff" } } }
            }
          },
          {
            "name": "nullTerminatedMap",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "null_terminated" } } },
              "value": { "name": "1", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "null_terminated" } } }
            }
          },
          {
            "name": "nullableMap",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "bits": [0, 1], "nullable": true, "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } },
              "value": { "name": "1", "bits": [0, 1], "nullable": true, "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } }
            }
          }
        ]
      }
    },
    "StructOverList": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "head", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "child", "definition": "ListChild" },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "StuffChild": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "b", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "StuffedListHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "values",
            "order": "lsb",
            "frame": { "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "00", "additional": [], "key": "20" }, "terminator": "00" },
            "type": {
              "kind": "list",
              "marking": { "kind": "terminated", "terminator": "00" },
              "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "00", "additional": [], "key": "20" },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } }
            }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "StuffedStringHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "name",
            "frame": { "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "00", "additional": [], "key": "20" }, "terminator": "00" },
            "type": {
              "kind": "text",
              "encoding": "utf16",
              "marking": { "kind": "stuffed", "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "00", "additional": [], "key": "20" }, "terminator": "00" }
            }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "StuffedValueClassField": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "child", "definition": "TwoBytes#2" },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "Tagged": {
      "doc": "Samples after an optional tag, whose presence is a bit of the flag header before them.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "tag", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8] } },
          {
            "name": "samples",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "unmarked" },
              "delta": { "step": 8 },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [16], "signed": true } }
            }
          }
        ]
      }
    },
    "Tailed": { "definition": "Tailed" },
    "TailedItems": {
      "doc": "Items that each run to the end of what holds them, so a list of them can only hold one.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "items", "order": "lsb", "type": { "kind": "list", "marking": { "kind": "count", "lengths": [8] }, "item": { "name": "0", "definition": "Tailed" } } }
        ]
      }
    },
    "TerminalListHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "values",
            "order": "lsb",
            "frame": { "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "7c", "additional": [], "key": "20" }, "terminator": "7c" },
            "type": {
              "kind": "list",
              "marking": { "kind": "terminated", "terminator": "7c" },
              "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "7c", "additional": [], "key": "20" },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } }
            }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "TerminalStringHolder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "name",
            "frame": { "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "7c", "additional": [], "key": "20" }, "terminator": "7c" },
            "type": {
              "kind": "text",
              "encoding": "ascii",
              "marking": { "kind": "stuffed", "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "7c", "additional": [], "key": "20" }, "terminator": "7c" }
            }
          },
          { "name": "trailer", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "Timestamps": {
      "doc": "Unsigned 32-bit timestamps read into Longs, with 16-bit steps, wrapping around from 4294967295 to 0.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "times",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "unmarked" }, "delta": { "step": 16 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [32] } } }
          }
        ]
      }
    },
    "TooBig": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "value", "bits": [0, 4], "type": { "kind": "natural", "flag_bits": 4 } }
        ]
      }
    },
    "TrailingFixtures.Framed": {
      "doc": "The tail ends before the checksum and the postfix, which end the value.",
      "order": "lsb",
      "frame": { "postfix": "7f", "checksum": { "width": 8, "polynomial": "7", "init": "0", "xor_out": "0", "reflect_in": false, "reflect_out": false } },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "first", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "second", "trailing": true, "type": { "kind": "natural", "lengths": [16], "signed": true } }
        ]
      }
    },
    "TrailingFixtures.Status": {
      "doc": "A status value sent with or without the fields at its end: a flag header, a number of several sizes and a nullable\nproperty before the tail, and a number of several sizes in it, whose size bits the header keeps either way.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "charging", "bits": [0, 1], "type": { "kind": "bool" } },
          { "name": "level", "bits": [1, 1], "type": { "kind": "natural", "lengths": [8, 16], "signed": true } },
          { "name": "mode", "bits": [2, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "voltage", "type": { "kind": "natural", "lengths": [16] } },
          { "name": "serviceVersion", "trailing": true, "type": { "kind": "natural", "lengths": [16] } },
          { "name": "uptime", "bits": [4, 1], "trailing": true, "type": { "kind": "natural", "lengths": [16, 32], "signed": true } }
        ]
      }
    },
    "TwoByteCmd": {
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "discriminators": { "CmdA": "01 00", "CmdB": "02 00" },
        "options": [
          {
            "name": "CmdA",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "param", "type": { "kind": "natural", "lengths": [8] } }
              ]
            }
          },
          {
            "name": "CmdB",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "param", "type": { "kind": "natural", "lengths": [16] } }
              ]
            }
          }
        ]
      }
    },
    "TwoBytes": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "b", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "UnmarkedSealed": { "definition": "UnmarkedSealed" },
    "UnmarkedSealedContainer": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "value", "definition": "UnmarkedSealed" }
        ]
      }
    },
    "UnownedGateContainer": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "bits": [0, 1], "nullable": true, "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "b", "nullable": true, "present_when": [10], "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "UnsizedStuffedChildParent": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "head", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "child", "definition": "StuffChild#2" }
        ]
      }
    },
    "UnsizedWithChecksum": {
      "order": "lsb",
      "frame": { "prefix": "11", "postfix": "22", "checksum": { "width": 16, "polynomial": "8005", "init": "0", "xor_out": "0", "reflect_in": true, "reflect_out": true } },
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "payload",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          }
        ]
      }
    },
    "ValueClassWithHeaderAndFooterFixtures.Holder": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "value",
            "frame": { "prefix": "55", "postfix": "aa", "checksum": { "width": 16, "polynomial": "8005", "init": "0", "xor_out": "0", "reflect_in": true, "reflect_out": true } },
            "type": { "kind": "natural", "lengths": [8], "signed": true }
          }
        ]
      }
    },
    "ValueNullTerminatedMapContainer": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "map",
            "order": "lsb",
            "type": {
              "kind": "map",
              "marking": { "kind": "count", "lengths": [8] },
              "key": { "name": "0", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "prefix8" } } },
              "value": { "name": "1", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "null_terminated" } } }
            }
          }
        ]
      }
    },
    "Waveform": {
      "doc": "Signed 16-bit samples, each after the first stored as a signed 8-bit step from the one before it.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "samples",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "unmarked" },
              "delta": { "step": 8 },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [16], "signed": true } }
            }
          }
        ]
      }
    },
    "Wide": {
      "doc": "Signed 32-bit items with 16-bit steps.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "values",
            "order": "lsb",
            "type": {
              "kind": "list",
              "marking": { "kind": "unmarked" },
              "delta": { "step": 16 },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [32], "signed": true } }
            }
          }
        ]
      }
    },
    "WithHeader": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "header", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "fraction", "type": { "kind": "range", "lengths": [8], "min": 0.0, "max": 1.0 } }
        ]
      }
    },
    "WrappedWithPrefixPostfix": {
      "order": "lsb",
      "frame": { "prefix": "aa", "postfix": "bb" },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "payload", "definition": "SizeDispatchedPayload" }
        ]
      }
    },
    "Wrapping": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "wrapper", "definition": "AliasFixtures.Inner" }
        ]
      }
    }
  },
  "definitions": {
    "AliasFixtures.Inner": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "value", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "Sample": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "raw",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "fixed_count", "count": 3 }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          },
          { "name": "tag", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "SensorReading": {
      "order": "lsb",
      "value_order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "channel", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "value", "bits": [0, 1], "type": { "kind": "natural", "lengths": [8, 16], "signed": true } },
          { "name": "calibrated", "type": { "kind": "bool" } }
        ]
      }
    },
    "u8": { "type": { "kind": "natural", "lengths": [8] } },
    "OverrideOrdinal": {
      "type": {
        "kind": "enum",
        "definition": "u8",
        "open": false,
        "values": [
          { "name": "FIRST", "value": 1 },
          { "name": "SECOND", "value": 2 },
          { "name": "THIRD", "value": 4 }
        ]
      }
    },
    "BigEndianFields": {
      "order": "lsb",
      "value_order": "msb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "value", "type": { "kind": "natural", "lengths": [16] } }
        ]
      }
    },
    "CharSizeVariant": {
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "size_dispatch": { "2": "CharSizeLarge", "1": "CharSizeSmall" },
        "discriminators": {
          "CharSizeLarge": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 43 68 61 72 46 69 65 6c 64 47 69 76 65 73 53 69 7a 65 50 6f 6c 79 6d 6f 72 70 68 69 63 53 75 62 74 79 70 65 73 44 69 73 74 69 6e 63 74 46 69 78 65 64 53 69 7a 65 73 46 69 78 74 75 72 65 73 2e 43 68 61 72 53 69 7a 65 4c 61 72 67 65",
          "CharSizeSmall": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 43 68 61 72 46 69 65 6c 64 47 69 76 65 73 53 69 7a 65 50 6f 6c 79 6d 6f 72 70 68 69 63 53 75 62 74 79 70 65 73 44 69 73 74 69 6e 63 74 46 69 78 65 64 53 69 7a 65 73 46 69 78 74 75 72 65 73 2e 43 68 61 72 53 69 7a 65 53 6d 61 6c 6c"
        },
        "options": [
          {
            "name": "CharSizeLarge",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "c", "type": { "kind": "char", "encoding": "ascii" } },
                { "name": "x", "type": { "kind": "natural", "lengths": [8], "signed": true } }
              ]
            }
          },
          {
            "name": "CharSizeSmall",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "c", "type": { "kind": "char", "encoding": "ascii" } }
              ]
            }
          }
        ]
      }
    },
    "BatteryLevel": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "level", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "ChecksummedChild": {
      "order": "lsb",
      "frame": {
        "checksum": { "width": 8, "polynomial": "7", "init": "0", "xor_out": "0", "reflect_in": false, "reflect_out": false },
        "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "7c", "additional": [], "key": "20" },
        "terminator": "7c"
      },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "b", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "RecordFixtures.Reading": {
      "doc": "A record of a sensor stream: a type byte, a length byte, then the bytes the length counts, which start with the\nflag header and the time step of every type, known or not.",
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "length_prefix": "prefix8",
        "fallback": "RecordFixtures.Reading.Other",
        "discriminators": { "Mark": "40", "Note": "30", "Run": "21", "RecordFixtures.Reading.Temperature": "20" },
        "options": [
          { "name": "Mark", "type": { "kind": "struct", "fields": [] } },
          {
            "name": "Note",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "step", "bits": [0, 2], "type": { "kind": "natural", "lengths": [8, 16, 32], "signed": true } },
                { "name": "text", "type": { "kind": "text", "encoding": "utf8", "marking": { "kind": "unmarked" } } }
              ]
            }
          },
          {
            "name": "RecordFixtures.Reading.Other",
            "doc": "A record of a type this reader does not know: its time step read like any other's, the rest kept as it is.",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "step", "bits": [0, 2], "type": { "kind": "natural", "lengths": [8, 16, 32], "signed": true } },
                { "name": "type", "type": { "kind": "discriminator", "lengths": [8] } },
                {
                  "name": "value",
                  "order": "lsb",
                  "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
                }
              ]
            }
          },
          {
            "name": "Run",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "step", "bits": [0, 2], "type": { "kind": "natural", "lengths": [8, 16, 32], "signed": true } },
                {
                  "name": "samples",
                  "order": "lsb",
                  "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [16] } } }
                }
              ]
            }
          },
          {
            "name": "RecordFixtures.Reading.Temperature",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "step", "bits": [0, 2], "type": { "kind": "natural", "lengths": [8, 16, 32], "signed": true } },
                { "name": "celsius", "type": { "kind": "natural", "lengths": [16], "signed": true } }
              ]
            }
          }
        ]
      }
    },
    "EncodeFlagIndexedLengthListFixtures.Item": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "b", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "ConventionSealed": {
      "order": "lsb",
      "frame": { "prefix": "11", "postfix": "22" },
      "type": {
        "kind": "sealed",
        "discriminators": { "ConventionSealedA": "01", "ConventionSealedEmpty": "03", "ConventionSealedZ": "02" },
        "options": [
          {
            "name": "ConventionSealedA",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "a", "type": { "kind": "natural", "lengths": [32], "signed": true } }
              ]
            }
          },
          { "name": "ConventionSealedEmpty", "type": { "kind": "struct", "fields": [] } },
          {
            "name": "ConventionSealedZ",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "z", "type": { "kind": "natural", "lengths": [8], "signed": true } }
              ]
            }
          }
        ]
      }
    },
    "ConventionEnum": {
      "type": {
        "kind": "enum",
        "definition": "u8",
        "open": false,
        "values": [
          { "name": "A", "value": 1 },
          { "name": "B", "value": 170 }
        ]
      }
    },
    "ConventionKey": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "key", "type": { "kind": "natural", "lengths": [16] } }
        ]
      }
    },
    "StuffChild": {
      "order": "lsb",
      "frame": { "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "7c", "additional": [], "key": "20" }, "terminator": "7c" },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "b", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "EmptyMarker": { "order": "lsb", "type": { "kind": "struct", "fields": [] } },
    "SomeEnum": {
      "type": {
        "kind": "enum",
        "definition": "u8",
        "open": false,
        "values": [
          { "name": "A", "value": 1 },
          { "name": "B", "value": 2 }
        ]
      }
    },
    "FlagEnumSizeVariant": {
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "size_dispatch": { "2": "FlagEnumWide" },
        "size_fallback": "FlagEnumPacked",
        "discriminators": {
          "FlagEnumPacked": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 46 6c 61 67 50 61 63 6b 65 64 45 6e 75 6d 49 6e 53 69 7a 65 50 6f 6c 79 6d 6f 72 70 68 69 63 53 75 62 74 79 70 65 44 69 73 70 61 74 63 68 65 73 42 79 53 69 7a 65 46 69 78 74 75 72 65 73 2e 46 6c 61 67 45 6e 75 6d 50 61 63 6b 65 64",
          "FlagEnumWide": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 46 6c 61 67 50 61 63 6b 65 64 45 6e 75 6d 49 6e 53 69 7a 65 50 6f 6c 79 6d 6f 72 70 68 69 63 53 75 62 74 79 70 65 44 69 73 70 61 74 63 68 65 73 42 79 53 69 7a 65 46 69 78 74 75 72 65 73 2e 46 6c 61 67 45 6e 75 6d 57 69 64 65"
        },
        "options": [
          {
            "name": "FlagEnumPacked",
            "type": {
              "kind": "struct",
              "fields": [
                {
                  "name": "mode",
                  "bits": [0, 2],
                  "type": {
                    "kind": "enum",
                    "open": false,
                    "values": [
                      { "name": "OFF", "value": 0 },
                      { "name": "LOW", "value": 1 },
                      { "name": "MED", "value": 2 },
                      { "name": "HIGH", "value": 3 }
                    ]
                  }
                },
                { "name": "x", "type": { "kind": "natural", "lengths": [16], "signed": true } }
              ]
            }
          },
          {
            "name": "FlagEnumWide",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "x", "type": { "kind": "natural", "lengths": [8], "signed": true } },
                { "name": "y", "type": { "kind": "natural", "lengths": [8], "signed": true } }
              ]
            }
          }
        ]
      }
    },
    "FramedChecksumItem": {
      "order": "lsb",
      "frame": { "prefix": "50", "postfix": "60", "checksum": { "width": 8, "polynomial": "7", "init": "0", "xor_out": "0", "reflect_in": false, "reflect_out": false } },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "v", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "RecordFixtures.Framed": {
      "doc": "Records whose subtypes have a frame of their own, which the length counts.",
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "length_prefix": "prefix8",
        "discriminators": { "Ended": "10", "Summed": "11" },
        "options": [
          {
            "name": "Ended",
            "frame": { "postfix": "55" },
            "type": {
              "kind": "struct",
              "fields": [
                {
                  "name": "data",
                  "order": "lsb",
                  "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
                }
              ]
            }
          },
          {
            "name": "Summed",
            "frame": { "checksum": { "width": 8, "polynomial": "7", "init": "0", "xor_out": "0", "reflect_in": false, "reflect_out": false } },
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "value", "type": { "kind": "natural", "lengths": [8], "signed": true } }
              ]
            }
          }
        ]
      }
    },
    "FramedChild": {
      "order": "lsb",
      "frame": { "prefix": "aa", "postfix": "bb", "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "7c", "additional": [], "key": "20" }, "terminator": "7c" },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "b", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "TwoBytes": {
      "order": "lsb",
      "frame": {
        "prefix": "55",
        "postfix": "aa",
        "checksum": { "width": 8, "polynomial": "7", "init": "0", "xor_out": "0", "reflect_in": false, "reflect_out": false },
        "stuffing": { "kind": "cobs" },
        "terminator": "00"
      },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "b", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "i16": { "type": { "kind": "natural", "lengths": [16], "signed": true } },
    "HandWrittenOptionFixtures.Command": {
      "doc": "[OpenEnumFixtures.Command], declared as a sealed layout of hand-written options.",
      "order": "lsb",
      "type": {
        "kind": "enum",
        "definition": "i16",
        "open": true,
        "values": [
          { "name": "Start", "value": 4096 },
          { "name": "Stop", "value": -257 }
        ]
      }
    },
    "HandWrittenOptionFixtures.Profile": {
      "doc": "The open enumeration [OpenEnumFixtures.Profile], declared as a sealed layout of hand-written options.",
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
    "ReadingOptions": {
      "doc": "How a reading was taken: the bits this version knows, over every other bit of the word.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "kelvin", "doc": "The reading is in kelvin rather than degrees.", "bits": [0, 1], "type": { "kind": "bool" } },
          { "name": "calibrated", "bits": [3, 1], "type": { "kind": "bool" } },
          { "name": "other", "doc": "The bits a later version sets.", "type": { "kind": "other_flags", "definition": "u8" } }
        ]
      }
    },
    "Info": {
      "doc": "Records of information whose types grew fields at their end, each bounded by its length.",
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "length_prefix": "prefix8",
        "fallback": "TrailingFixtures.Info.Other",
        "discriminators": { "TrailingFixtures.Info.Battery": "02", "Device": "01" },
        "options": [
          {
            "name": "TrailingFixtures.Info.Battery",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "percent", "type": { "kind": "natural", "lengths": [8] } }
              ]
            }
          },
          {
            "name": "Device",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "model", "type": { "kind": "natural", "lengths": [16] } },
                { "name": "serial", "trailing": true, "type": { "kind": "natural", "lengths": [64] } },
                { "name": "word", "trailing": true, "type": { "kind": "natural", "lengths": [16] } }
              ]
            }
          },
          {
            "name": "TrailingFixtures.Info.Other",
            "doc": "The discriminator takes no bytes, so it may follow the tail.",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "first", "type": { "kind": "natural", "lengths": [8], "signed": true } },
                { "name": "second", "trailing": true, "type": { "kind": "natural", "lengths": [8], "signed": true } },
                { "name": "type", "type": { "kind": "discriminator", "lengths": [8] } }
              ]
            }
          }
        ]
      }
    },
    "Level3": {
      "order": "lsb",
      "frame": { "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "7a", "additional": [], "key": "20" }, "terminator": "7a" },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "v", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "Level2": {
      "order": "lsb",
      "frame": { "stuffing": { "kind": "xor", "escape": "7e", "delimiter": "7c", "additional": [], "key": "20" }, "terminator": "7c" },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "inner", "definition": "Level3" },
          { "name": "t2", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "Span": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "low", "type": { "kind": "natural", "lengths": [16], "signed": true } },
          { "name": "high", "type": { "kind": "natural", "lengths": [16], "signed": true } }
        ]
      }
    },
    "EncodeListFixtures.Item": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "valueA", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "valueB", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "valueC", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "LongByteLengthListItem": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "v", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "HandWrittenOptionFixtures.Mode": {
      "doc": "A mode of named values beside one that carries a level, and any other kept as its value.",
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "fallback": "Unknown",
        "discriminators": { "Idle": "01", "HandWrittenOptionFixtures.Mode.Level": "03", "Running": "02" },
        "options": [
          { "name": "Idle", "type": { "kind": "struct", "fields": [] } },
          {
            "name": "HandWrittenOptionFixtures.Mode.Level",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "value", "type": { "kind": "natural", "lengths": [16], "signed": true } }
              ]
            }
          },
          { "name": "Running", "type": { "kind": "struct", "fields": [] } },
          {
            "name": "Unknown",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "raw", "type": { "kind": "discriminator", "lengths": [8] } }
              ]
            }
          }
        ]
      }
    },
    "HandWrittenOptionFixtures.Record": {
      "doc": "Type-length-value records of a hand-written option, a sub-layout and a sub-layout fallback keeping the rest.",
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "length_prefix": "prefix8",
        "fallback": "HandWrittenOptionFixtures.Record.Other",
        "discriminators": { "HandWrittenOptionFixtures.Record.Level": "02", "Ping": "01" },
        "options": [
          {
            "name": "HandWrittenOptionFixtures.Record.Level",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "value", "type": { "kind": "natural", "lengths": [16], "signed": true } }
              ]
            }
          },
          {
            "name": "HandWrittenOptionFixtures.Record.Other",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "type", "type": { "kind": "discriminator", "lengths": [8] } },
                {
                  "name": "rest",
                  "order": "lsb",
                  "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
                }
              ]
            }
          },
          { "name": "Ping", "type": { "kind": "struct", "fields": [] } }
        ]
      }
    },
    "Key": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "keyValue", "type": { "kind": "natural", "lengths": [16] } }
        ]
      }
    },
    "EncodeMapFixtures.Value": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "value", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "u16": { "type": { "kind": "natural", "lengths": [16] } },
    "OpCode": {
      "order": "lsb",
      "type": {
        "kind": "enum",
        "definition": "u16",
        "open": false,
        "values": [
          { "name": "CONNECT", "value": 256 },
          { "name": "DISCONNECT", "value": 1 }
        ]
      }
    },
    "NestedChecksumFixtures.Inner": {
      "order": "lsb",
      "frame": { "prefix": "01", "checksum": { "width": 16, "polynomial": "8005", "init": "0", "xor_out": "0", "reflect_in": true, "reflect_out": true } },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "count", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "NullableItemPoint": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "x", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          { "name": "y", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "NullableListItem": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "v", "type": { "kind": "natural", "lengths": [8], "signed": true } }
        ]
      }
    },
    "OffsetOrdinal": {
      "type": {
        "kind": "enum",
        "definition": "u8",
        "open": false,
        "values": [
          { "name": "FIRST", "value": 1 },
          { "name": "SECOND", "value": 2 },
          { "name": "THIRD", "value": 3 }
        ]
      }
    },
    "OpenEnumFixtures.Profile": {
      "doc": "The profile a connection runs, one of the known ones or any other.",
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
    "OpenEnumFixtures.Command": {
      "doc": "A command code of two bytes, read as a signed number in the frame's order.",
      "order": "lsb",
      "type": {
        "kind": "enum",
        "definition": "i16",
        "open": true,
        "values": [
          { "name": "Start", "value": 4096 },
          { "name": "Stop", "value": -257 }
        ]
      }
    },
    "OpenEnumFixtures.Mode": {
      "doc": "An open enumeration declared as a sealed layout, read as the DATA objects of its sub-layouts.",
      "type": {
        "kind": "enum",
        "definition": "u8",
        "open": true,
        "values": [
          { "name": "Idle", "value": 1 },
          { "name": "Running", "value": 2 }
        ]
      }
    },
    "TriStateOrdinal": {
      "type": {
        "kind": "enum",
        "definition": "u8",
        "open": false,
        "values": [
          { "name": "FIRST", "value": 0 },
          { "name": "SECOND", "value": 1 },
          { "name": "THIRD", "value": 2 }
        ]
      }
    },
    "ResponseCode": {
      "type": {
        "kind": "enum",
        "definition": "u8",
        "open": false,
        "values": [
          { "name": "ACCEPTED", "value": 0 },
          { "name": "REJECTED", "value": 1 },
          { "name": "INVALID_CRC", "value": 2 },
          { "name": "INVALID_STATE", "value": 3 }
        ]
      }
    },
    "NestedFlagHeader": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "flag", "bits": [0, 1], "type": { "kind": "bool" } }
        ]
      }
    },
    "NestedLeadingBoolean": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "flag", "type": { "kind": "bool" } }
        ]
      }
    },
    "BatteryCharge": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "level", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "SensorReading#2": {
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "channel", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "value", "bits": [0, 1], "type": { "kind": "natural", "lengths": [8, 16], "signed": true } },
          { "name": "calibrated", "type": { "kind": "bool" } }
        ]
      }
    },
    "SensorEvent": {
      "order": "lsb",
      "frame": { "prefix": "10" },
      "type": {
        "kind": "sealed",
        "discriminators": { "Swipe": "02", "Tap": "01" },
        "options": [
          {
            "name": "Swipe",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "reading", "definition": "SensorReading#2" }
              ]
            }
          },
          {
            "name": "Tap",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "count", "type": { "kind": "natural", "lengths": [8], "signed": true } }
              ]
            }
          }
        ]
      }
    },
    "SizeDispatchedPayload": {
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "size_dispatch": { "4": "FourBytePayload", "9": "NineBytePayload" },
        "discriminators": {
          "FourBytePayload": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 46 6f 75 72 42 79 74 65 50 61 79 6c 6f 61 64",
          "NineBytePayload": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 4e 69 6e 65 42 79 74 65 50 61 79 6c 6f 61 64"
        },
        "options": [
          {
            "name": "FourBytePayload",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "value", "type": { "kind": "natural", "lengths": [32] } }
              ]
            }
          },
          {
            "name": "NineBytePayload",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "a", "type": { "kind": "natural", "lengths": [32] } },
                { "name": "b", "type": { "kind": "natural", "lengths": [32] } },
                { "name": "c", "type": { "kind": "natural", "lengths": [8] } }
              ]
            }
          }
        ]
      }
    },
    "State": {
      "order": "lsb",
      "type": {
        "kind": "enum",
        "definition": "u16",
        "open": false,
        "values": [
          { "name": "NONE", "value": 0 },
          { "name": "INITIALIZING", "value": 1 },
          { "name": "IDLE", "value": 2 },
          { "name": "MEASUREMENT", "value": 3 },
          { "name": "ERROR", "value": 4 }
        ]
      }
    },
    "Status": {
      "order": "msb",
      "type": {
        "kind": "enum",
        "definition": "u16",
        "open": false,
        "values": [
          { "name": "OFF", "value": 0 },
          { "name": "ON", "value": 1 }
        ]
      }
    },
    "DeltaCodedFixtures.Packet": {
      "doc": "A record of a sensor stream: samples raw or delta-coded by type, so the reader knows which by the type alone.",
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "length_prefix": "prefix8",
        "fallback": "DeltaCodedFixtures.Packet.Other",
        "discriminators": { "DeltaCodedFixtures.Packet.Battery": "03", "Delta": "02", "Raw": "01" },
        "options": [
          {
            "name": "DeltaCodedFixtures.Packet.Battery",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "level", "type": { "kind": "natural", "lengths": [8] } }
              ]
            }
          },
          {
            "name": "Delta",
            "type": {
              "kind": "struct",
              "fields": [
                {
                  "name": "samples",
                  "order": "lsb",
                  "type": {
                    "kind": "list",
                    "marking": { "kind": "unmarked" },
                    "delta": { "step": 8 },
                    "item": { "name": "0", "type": { "kind": "natural", "lengths": [16], "signed": true } }
                  }
                }
              ]
            }
          },
          {
            "name": "DeltaCodedFixtures.Packet.Other",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "type", "type": { "kind": "discriminator", "lengths": [8] } },
                {
                  "name": "value",
                  "order": "lsb",
                  "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
                }
              ]
            }
          },
          {
            "name": "Raw",
            "type": {
              "kind": "struct",
              "fields": [
                {
                  "name": "samples",
                  "order": "lsb",
                  "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [16], "signed": true } } }
                }
              ]
            }
          }
        ]
      }
    },
    "ListChild": {
      "order": "lsb",
      "frame": { "stuffing": { "kind": "xor", "escape": "7e", "delimiter": "7c", "additional": [], "key": "20" }, "terminator": "7c" },
      "type": {
        "kind": "struct",
        "fields": [
          {
            "name": "values",
            "order": "lsb",
            "frame": { "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "00", "additional": [], "key": "20" }, "terminator": "00" },
            "type": {
              "kind": "list",
              "marking": { "kind": "terminated", "terminator": "00" },
              "stuffing": { "kind": "xor", "escape": "7d", "delimiter": "00", "additional": [], "key": "20" },
              "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } }
            }
          },
          { "name": "tag", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "TwoBytes#2": {
      "order": "lsb",
      "frame": { "stuffing": { "kind": "cobs" }, "terminator": "00" },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "b", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    },
    "Tailed": {
      "doc": "An item ending in an unsized tail, which runs to the end of what holds it.",
      "order": "lsb",
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "header", "type": { "kind": "natural", "lengths": [8], "signed": true } },
          {
            "name": "tail",
            "order": "lsb",
            "type": { "kind": "list", "marking": { "kind": "unmarked" }, "item": { "name": "0", "type": { "kind": "natural", "lengths": [8] } } }
          }
        ]
      }
    },
    "UnmarkedSealed": {
      "order": "lsb",
      "type": {
        "kind": "sealed",
        "discriminators": {
          "One": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 55 6e 6d 61 72 6b 65 64 53 65 61 6c 65 64 2e 4f 6e 65",
          "Three": "63 6f 6d 2e 73 70 6c 65 6e 64 6f 2e 6b 61 6c 75 67 61 2e 62 79 74 65 73 2e 65 78 61 6d 70 6c 65 2e 66 6f 72 6d 61 74 2e 55 6e 6d 61 72 6b 65 64 53 65 61 6c 65 64 2e 54 68 72 65 65"
        },
        "options": [
          {
            "name": "One",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "a", "type": { "kind": "natural", "lengths": [32], "signed": true } }
              ]
            }
          },
          {
            "name": "Three",
            "type": {
              "kind": "struct",
              "fields": [
                { "name": "x", "type": { "kind": "natural", "lengths": [8], "signed": true } },
                { "name": "y", "type": { "kind": "natural", "lengths": [8], "signed": true } },
                { "name": "z", "type": { "kind": "natural", "lengths": [8], "signed": true } }
              ]
            }
          }
        ]
      }
    },
    "StuffChild#2": {
      "order": "lsb",
      "frame": { "stuffing": { "kind": "csafe", "escape": "f3", "mask": "03" } },
      "type": {
        "kind": "struct",
        "fields": [
          { "name": "a", "type": { "kind": "natural", "lengths": [8] } },
          { "name": "b", "type": { "kind": "natural", "lengths": [8] } }
        ]
      }
    }
  }
}
""",
).joinToString("")
