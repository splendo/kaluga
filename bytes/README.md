# Bytes

Working with binary data: `ByteArray` utilities and byte orders, 24-, 40- and 48-bit integers, IEEE 11073 medical floats, byte stuffing, string codecs, SHA-1, CRC, and a serialization format for byte-packed wire layouts with code generation of data classes and zero-copy views.

This is a feature group of [Kaluga](https://github.com/splendo/kaluga), containing the following modules:

| Module | Usage | Artifact | Android | iOS | JVM | JS | WasmJS | macOS | tvOS | watchOS |
|---|---|---|:-:|:-:|:-:|:-:|:-:|:-:|:-:|:-:|
| [core](core/) | ByteArray utilities, hex conversion, `ByteOrder` and numeric byte encoding | `com.splendo.kaluga.bytes:core` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| [integer](integer/) | 24-, 40- and 48-bit integers (`Int24`, `UInt24`, …) | `com.splendo.kaluga.bytes:integer` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| [medfloat](medfloat/) | IEEE 11073 medical floats (`MedFloat16`, `MedFloat32`) | `com.splendo.kaluga.bytes:medfloat` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| [stuffing](stuffing/) | Byte stuffing schemes (CSafe, Xor, SLIP, COBS) | `com.splendo.kaluga.bytes:stuffing` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| [strings](strings/) | Encoding and decoding Chars and Strings to and from bytes | `com.splendo.kaluga.bytes:strings` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| [hash](hash/) | SHA-1 digests | `com.splendo.kaluga.bytes:hash` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| [crc](crc/) | Cyclic Redundancy Check (CRC) calculation | `com.splendo.kaluga.bytes:crc` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| [annotations](annotations/) | Annotations describing a byte-packed wire layout | `com.splendo.kaluga.bytes:annotations` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| [layout](layout/) | Compiling and validating byte-packed wire layouts | `com.splendo.kaluga.bytes:layout` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| [serialization](serialization/) | `BytesFormat`, a Kotlin Serialization format for byte-packed wire layouts | `com.splendo.kaluga.bytes:serialization` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| [view](view/) | Runtime support for the zero-copy views generated from `@BytesLayout` interfaces | `com.splendo.kaluga.bytes:view` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| [schema](schema/) | The `kaluga-bytes-layout` format of exported layouts, and a model to read and write it | `com.splendo.kaluga.bytes:schema` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ |
| [ksp](ksp/) | KSP processor that generates data classes and zero-copy views from `@BytesLayout` interfaces (build-time) | `com.splendo.kaluga.bytes:ksp` |  |  | ✅ |  |  |  |  |  |
| [plugin](plugin/) | Gradle plugin wiring up the bytes code generation (build-time) | `com.splendo.kaluga.bytes.plugin` |  |  | ✅ |  |  |  |  |  |
