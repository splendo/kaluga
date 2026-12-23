# Bytes Schema

| Android | iOS | JVM | JS | WasmJS | macOS | tvOS | watchOS |
|:-:|:-:|:-:|:-:|:-:|:-:|:-:|:-:|
| ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |

The `kaluga-bytes-layout` format, and a Kotlin model to read and write it. A schema in this format is a JSON file that describes byte-packed wire layouts completely: every field, where it sits, how many bytes it takes and in which order, and what wraps it. The [bytes code generator](../ksp/#schema-export) writes the layouts of a module as one.

A schema is meant for a reader that is not the module itself. A codec generator in another language reads it to generate encoders and decoders for the same bytes. A Kotlin tool reads it with this module to describe the bytes of a value without the classes that declare its layout, for instance a packet debugger naming each field of a captured message.

This README is the reference of the format.

## Installing

This library is available on Maven Central. You can import Kaluga Bytes Schema as follows:

```kotlin
repositories {
    // ...
    mavenCentral()
}
// ...
dependencies {
    // ...
    implementation("com.splendo.kaluga.bytes:schema:$kalugaVersion")
}
```

## Usage

`Schema.read` parses a schema into the model, and `Schema.write` writes the model back as the text a schema file holds:

```kotlin
val schema = Schema.read(file.readText())
val record = schema.layouts.getValue("Record")
val definition = when (record) {
    is Definition -> record
    is DefinitionReference -> schema.definitions.getValue(record.definition)
}
when (val type = definition.type) {
    is Type.Structure -> type.fields.forEach { println(it.name) }
    is Type.Sealed -> type.options.forEach { println(it.name) }
    else -> println(type)
}
```

Every key of the format is a property of the model, named in camel case: `value_order` is `Definition.valueOrder`. Every `kind` is a class: a type is a `Type`, a marking a `TextMarking` or `CollectionMarking`, a byte stuffing scheme a `Stuffing`.

Reading is strict, as a codec generator has to be: a key or `kind` the format does not define, a document of another format or version, or a field with both or neither of `definition` and `type` throws an `IllegalArgumentException`. Writing leaves out every key that is absent or has its default value, and lays the text out as the code generator does, so a schema read and written again is the same text.

## The format

### Conventions

- **Keys** are `snake_case`. A key with its default value, `false`, an empty list or no value at all, is left out.
- **Key order** is the order the tables below list them in, `kind` first. A reader should not depend on it.
- **Byte strings**, such as a prefix or a discriminator, are hex: two lowercase digits per byte, separated by spaces (`"7e 7f"`). A checksum parameter is a number in hex without leading zeros (`"1021"`).
- **Lengths** are in bits: `"lengths": [8, 16]` is one or two bytes.
- **Byte orders** are `"lsb"`, least significant byte first, and `"msb"`, most significant byte first.
- **Documentation** is `doc`: the KDoc of the declaration, without its comment markers and line prefixes, its lines separated by `\n`.
- **Layout**: two spaces of indentation per level; an array of numbers, strings or booleans on one line; an object on one line where that line is at most 160 characters and the object holds no array of objects or arrays.

### The document

```json
{
  "format": "kaluga-bytes-layout",
  "version": 2,
  "source": "The @BytesLayout interfaces of Generated, exported by the Kaluga bytes KSP processor",
  "layouts": {
    "Chunk": { "doc": "A chunk of the stream.", "order": "lsb", "type": { "kind": "struct", "fields": [ … ] } },
    "Record": { "definition": "Record" }
  },
  "definitions": {
    "Record": { "order": "lsb", "type": { "kind": "sealed", … } },
    "u8": { "type": { "kind": "natural", "lengths": [8] } }
  }
}
```

| Key | Value |
|---|---|
| `format` | `"kaluga-bytes-layout"` |
| `version` | `2` |
| `source` | What the layouts were exported from, for a reader to show. |
| `layouts` | The top-level layouts, by name. Each is a definition written in place, or `{ "definition": "<name>" }` where the layout is also nested in another and so is written once, as that definition. |
| `definitions` | The types written once and referred to by name, in the order they were met: nested layouts, enumerations, the shared start of the options of a sealed type, and the integer definitions (`u8`, `u16`, `i8`, …) an enumeration or an `other_flags` field is read as. |

A name is the simple name of a layout or enumeration; where two share one, both take their nested name (`Outer.Inner`), and where those clash too, their qualified name. A type that is written in more than one way, such as under another byte order, gets a definition per further way, numbered `Name#2`, `Name#3`.

### Definitions

A definition is a type and how it sits in its bytes.

| Key | Value |
|---|---|
| `doc` | Its documentation. |
| `order` | The byte order the type is written in. A definition without one is a single byte, or an integer definition, read in the order of the definition that refers to it. |
| `value_order` | The byte order of the values inside the type, where it differs from `order`. A structure can be written in one order while the numbers in it are in the other. |
| `frame` | What wraps its bytes, see [Frames](#frames). |
| `type` | The type, see [Types](#types). |

### Fields

A field of a structure, the item, key or value of a collection, and an option of a sealed or open type are all fields: how it sits in its holder, then either its `type` in place, or the `definition` its type is.

| Key | Value |
|---|---|
| `name` | Its name. An item, key or value is named by its position: `"0"`, `"1"`. |
| `doc` | Its documentation. |
| `index` | Its position among the elements of its holder, where that differs from its place in the list. |
| `bits` | `[first, width]`: the bits of its holder's flag header it owns. See [The flag header](#the-flag-header). |
| `order` | Its byte order, where it differs from the values around it: a field without one takes the `value_order` of its holder, or its `order` where that has none. A structure, sealed type or collection always states its own. |
| `value_order` | The byte order of the values inside it, where it differs from `order`. |
| `nullable` | `true` where the flag header says whether it is present: its first bit, or the bits of `present_when`. |
| `present_when` | The flag header bits that, all set, mean it is present. |
| `trailing` | `true` where it is in the optional tail of its holder: present when the bytes of the value reach it, absent when they end before it. |
| `reserved` | `[before, after]`: the number of padding bytes before and after it. |
| `max_length` | The most items, or entries of a map, it holds; for a string, the most bytes of characters. |
| `definition` | The name of the definition its type is. A field that refers to a definition has no `order`, `value_order`, `frame` or `type`. |
| `frame` | What wraps its bytes. |
| `type` | Its type. |

### The flag header

A structure starts with a flag header that holds the booleans, presence bits and small numbers of its fields, and is as many bytes as its highest bit needs. Header bit `n` is bit `n mod 8` of header byte `n div 8`, and the header bytes follow the `order` of the structure like everything else in it.

A field owns the bits `bits` names. When it is `nullable` without `present_when`, the first of them says whether it is present. The others, least significant first, hold:

- for a `bool`, its value;
- for a number of several `lengths`, the position in `lengths` of the length it is written in;
- for a `natural` with `flag_bits`, its value, sign-extended when `signed`;
- for an `enum` without a `definition`, the ordinal of its entry;
- for a collection marked `flag_count`, its number of items.

An `other_flags` field owns no bits: it is the whole header as the integer its `definition` names, with the bits other fields own or read cleared, and fixes the header at that width.

### Types

A type is an object keyed on its `kind`.

| `kind` | Keys | Bytes |
|---|---|---|
| `bool` | | A bit of the flag header where the field has `bits`, otherwise a bit of the body: consecutive ones share a byte, least significant bit first, until it is full or another field follows. |
| `natural` | `lengths` or `flag_bits`, `signed` | An integer, two's complement when `signed`; with `flag_bits`, that many bits of the flag header and no bytes. |
| `scalar` | `lengths`, `signed`, `multiplier`, `decimal_exponent`, `binary_exponent`, `offset` | A number, written as the integer `round(value × multiplier × 10^decimal_exponent × 2^binary_exponent + offset)`. |
| `decimal` | `lengths` | An IEEE 754 number: 32 bits single, 64 bits double precision. |
| `medfloat` | `lengths` | An IEEE 11073 medical float: 16 bits SFLOAT, 32 bits FLOAT. |
| `range` | `lengths`, `min`, `max` | A number from `min` to `max`, written as the unsigned integer `round((value − min) / (max − min) × (2^bits − 1))`. |
| `discriminator` | `lengths`, `signed` | The discriminator a `fallback` option was read for, as an integer. It takes no bytes in the option: it is the discriminator before it. |
| `text` | `encoding`, `marking` | A string: `encoding` is `utf8`, `ascii`, `iso_8859_1` or `utf16`, `marking` how its end is known, see [Markings](#markings). |
| `char` | `encoding` | A single character. |
| `enum` | `definition`, `open`, `values` | An enumeration: the integer `definition` names, each of its `values` an entry `{ "name", "doc", "value" }` with the integer it is written as. Without a `definition` it is held in the field's `bits` as the ordinal of its entry. When `open`, a value no entry names is kept rather than rejected. |
| `other_flags` | `definition` | The flag header as the integer `definition` names, see [The flag header](#the-flag-header). |
| `struct` | `base`, `fields` | The flag header, then each of `fields` in turn. With a `base`, the fields of the struct definition it names come first, sharing the header. |
| `list` | `marking`, `delta`, `null_if_empty`, `stuffing`, `item` | Items, each the field `item`, their number known by `marking`. |
| `map` | `marking`, `delta`, `null_if_empty`, `stuffing`, `key`, `value` | Entries, each the field `key` followed by the field `value`, their number known by `marking`. |
| `sealed` | `length_prefix`, `flag_bits`, `base`, `fallback`, `fallback_owns_discriminator`, `size_dispatch`, `size_fallback`, `discriminators`, `options` | One of `options`, selected by the discriminator before it. |
| `open` | `discriminators`, `options` | One of `options`, each preceded by its discriminator. |
| `contextual` | `elements` | Elements whose layout their holder decides. |

Of a collection:

- `delta` is `{ "step": <bits> }` where the items are delta coded: the first item in full, then the signed difference to every next one in `step` bits, added modulo 2 to the power of the item's size.
- `null_if_empty` is `true` where an empty collection stands for the field being absent.
- `stuffing` is the byte stuffing of the items, where they end in a terminator they may not hold, see [Byte stuffing](#byte-stuffing).

Of a sealed type:

- `discriminators` holds the bytes of the discriminator of each option, by option name.
- `length_prefix`, where present, is the `kind` of a [marking](#markings) that writes the number of bytes of the option between the discriminator and the option: `"prefix8"`, `"prefix16"` or `"prefix_overflow"`.
- `fallback` is the option a discriminator no other option has selects. It is laid out as any other, and its `discriminator` field holds the discriminator it was read for. With `fallback_owns_discriminator` it has no such field and starts at the discriminator instead, which its own leading fields read.
- `flag_bits`, where present, is the width of the discriminator in the flag header of the struct holding the sealed type, at the field's `bits` index, in place of bytes before the option.
- `size_dispatch`, by the number of bytes of the value, names the option of that size where no discriminator is written, and `size_fallback` the option of any other size.
- `base` is the struct definition every option starts with, written in each option's struct as its `base`, so a reader can take those fields from any option without knowing which.
- `options` are fields, each holding a `struct`.

### Markings

How the end of a string or the number of items of a collection is known is an object keyed on its `kind`. The length a prefix holds is the number of bytes of a string, and the number of items of a collection.

| `kind` | Keys | Of | Bytes |
|---|---|---|---|
| `unmarked` | | both | Nothing: it runs to the end of its holder. |
| `prefix8` | | both | The length in a byte, first. |
| `prefix16` | | both | The length in two bytes, first. |
| `prefix_overflow` | `sentinel` | both | The length in a byte or, where it does not fit, the byte `sentinel` and the length in two bytes. |
| `terminated` | `terminator` | both | The byte `terminator` after the last. |
| `null_terminated` | | text | A zero byte after the last character. |
| `stuffed` | `stuffing`, `terminator` | text | The characters byte-stuffed, then the byte `terminator`. |
| `fixed` | `length` | text | Always `length` bytes, padded with zero bytes. |
| `fixed_count` | `count` | collection | Always `count` items: nothing is written. |
| `count` | `lengths` | collection | The number of items, first, as an integer of `lengths`. |
| `flag_count` | `bits` | collection | The number of items in `bits` bits of the flag header, at the field's `bits`. |

### Frames

A frame wraps the bytes of a definition or field: in order, `prefix`, the bytes of the type, the `checksum` over them and `postfix`.

| Key | Value |
|---|---|
| `prefix` | The bytes before. |
| `postfix` | The bytes after. |
| `checksum` | A CRC over the bytes of the type, written in the `value_order` of what it frames: `{ "width", "polynomial", "init", "xor_out", "reflect_in", "reflect_out" }`, the parameters of the [Rocksoft model](https://reveng.sourceforge.io/crc-catalogue/), `width` in bits and the others in hex. |
| `stuffing` | The byte stuffing of the bytes of the type and the checksum. |
| `terminator` | The byte after the stuffed bytes, which ends them; without one, they run to the end of their holder. |

### Byte stuffing

A byte stuffing scheme is an object keyed on its `kind`; its bytes are hex.

| `kind` | Keys | Scheme |
|---|---|---|
| `csafe` | `escape`, `mask` | CSAFE: the bytes that share the bits of `escape` outside `mask` are written as `escape` followed by their bits within `mask`. |
| `xor` | `escape`, `delimiter`, `additional`, `key` | PPP or HDLC style: `delimiter`, `escape` and each byte of `additional` are written as `escape` followed by the byte XORed with `key`. |
| `slip` | `end`, `escape`, `escaped_end`, `escaped_esc` | SLIP (RFC 1055): `end` is written as `escape escaped_end`, and `escape` as `escape escaped_esc`. |
| `cobs` | | Consistent Overhead Byte Stuffing, which leaves no zero byte. |
