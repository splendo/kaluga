/*
 Copyright 2025 Splendo Consulting B.V. The Netherlands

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

package com.splendo.kaluga.bluetooth.annotations

import com.splendo.kaluga.bytes.annotations.Generate

/**
 * Marks a class as the definition of a Bluetooth device. The `com.splendo.kaluga.bluetooth.plugin` generates a typed
 * client and/or server (and their `Bluetooth` and `Simulated` implementations) from it, derived from the
 * [BluetoothService] properties the class exposes.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.SOURCE)
annotation class Bluetooth

/**
 * Overrides the simple name of the client type generated for a [Bluetooth] device. Defaults to `<DeviceName>Client`.
 * @property name the simple name to use for the generated client.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.SOURCE)
annotation class BluetoothClientName(val name: String)

/**
 * Overrides the simple name of the server type generated for a [Bluetooth] device. Defaults to `<DeviceName>Server`.
 * @property name the simple name to use for the generated server.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.SOURCE)
annotation class BluetoothServerName(val name: String)

/**
 * Marks a class as a GATT service of a [Bluetooth] device.
 * The [BluetoothCharacteristic] properties it exposes define the service's characteristics.
 * @property uuid the service UUID, either 16-bit shorthand (e.g. `"180a"`) or the full 128-bit form.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class BluetoothService(val uuid: String)

/**
 * Marks a class as a GATT characteristic of a [BluetoothService].
 * Its properties, annotated with access markers such as [Readable], [Writable], [Notifiable] or [Indicatable],
 * define the characteristic's value(s) and how they may be accessed.
 * @property uuid the characteristic UUID, either 16-bit shorthand or the full 128-bit form.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class BluetoothCharacteristic(val uuid: String)

/**
 * Marks a class as a GATT descriptor of a [BluetoothCharacteristic].
 * Like a characteristic, its properties define the descriptor's value(s) and access.
 *
 * NOTE: Descriptors for servers are not supported by Apple platforms.
 *
 * @property uuid the descriptor UUID, either 16-bit shorthand or the full 128-bit form.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.BINARY)
annotation class BluetoothDescriptor(val uuid: String)

/**
 * The local name a generated server advertises for a [Bluetooth] device.
 * @property name the advertised local name.
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.SOURCE)
annotation class AdvertisingName(val name: String)

/**
 * Marks a [BluetoothService] property of a [Bluetooth] device so that its UUID is included in the service UUIDs a generated server advertises.
 */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.SOURCE)
annotation class Advertising

/**
 * Marks a characteristic or descriptor property as readable, generating a GATT read for it.
 */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.BINARY)
annotation class Readable

/**
 * Marks a characteristic or descriptor property as writable with a response, generating a GATT write for it.
 */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.BINARY)
annotation class Writable

/**
 * Marks a characteristic or descriptor property as writable without a response, generating a GATT write-without-response for it.
 */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.BINARY)
annotation class WritableWithoutResponse

/**
 * Marks a characteristic or descriptor property as writable with an authenticated signed write.
 */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.BINARY)
annotation class WritableSigned

/**
 * Marks a characteristic property as notifiable: the server can push value changes to subscribed clients without
 * acknowledgement, and the client can observe them.
 */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.BINARY)
annotation class Notifiable

/**
 * Marks a characteristic property as indicatable: like [Notifiable], but each pushed value change is acknowledged by the client.
 */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.BINARY)
annotation class Indicatable

/**
 * Marks a characteristic or descriptor property as requiring an encrypted (bonded) connection to access.
 */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.BINARY)
annotation class Encrypted

/**
 * Chooses what a characteristic or descriptor property typed by a `@BytesLayout` interface is read, written and
 * notified as: [Generate.VIEW], the zero-copy view the bytes processor generates for the layout (`XFrame` for a sealed
 * one), or [Generate.DATA], the layout interface itself, serialized through `XData.InterfaceSerializer`.
 *
 * A generation can be used when it was successfully generated for the layout. A view also has to read the
 * attribute's bytes in place, which rules out the view of a layout that is byte-stuffed as a whole.
 *
 * With one generation, the value is handled as that one, and it is an error if it cannot be used. With several, the
 * value is handled as the first that can be used. Without this annotation a value is handled as
 * `@LayoutAs(Generate.VIEW, Generate.DATA)`.
 *
 * @property generations the generations of the layout to handle the value as, in order of preference, each named once.
 */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.BINARY)
annotation class LayoutAs(vararg val generations: Generate)

/**
 * How the bytes a remote device sends for a characteristic or descriptor value are decoded.
 */
enum class Decoding {

    /**
     * Bytes that do not hold the value raise the [kotlinx.serialization.SerializationException] rejecting them: a read
     * throws it and a notification flow fails with it.
     */
    STRICT,

    /**
     * Bytes that do not hold the value are reported rather than raised: a notification is a
     * `BytesResult.Invalid` holding them and a read is the response's `InvalidData`, so neither the read nor the
     * notification flow is interrupted by a device that sends something unexpected.
     */
    SAFE,
}

/**
 * Chooses how a characteristic or descriptor property is decoded from the bytes a remote device sends, overriding the
 * module's `decoding` option, which is [Decoding.STRICT] when it is not set.
 *
 * Only a value that is decoded can be [Decoding.SAFE]. A `ByteArray` value is the bytes themselves, and a value handled
 * as the [Generate.VIEW] of its layout reads those bytes in place, so neither decodes and annotating either is an error.
 * Name [Generate.DATA] in [LayoutAs] to have a layout-typed value decoded.
 *
 * @property decoding how the value is decoded.
 */
@Target(AnnotationTarget.PROPERTY)
@Retention(AnnotationRetention.BINARY)
annotation class DecodeAs(val decoding: Decoding)
