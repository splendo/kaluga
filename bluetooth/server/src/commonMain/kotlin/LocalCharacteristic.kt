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

package com.splendo.kaluga.bluetooth.server

import com.splendo.kaluga.base.collections.concurrentMutableMapOf
import com.splendo.kaluga.base.utils.EmptyCompletableDeferred
import com.splendo.kaluga.bluetooth.Characteristic
import com.splendo.kaluga.bluetooth.CharacteristicProperty
import com.splendo.kaluga.bluetooth.Descriptor
import com.splendo.kaluga.bluetooth.GattResponse
import com.splendo.kaluga.bluetooth.UUID
import com.splendo.kaluga.bytes.serialization.BytesFormat
import com.splendo.kaluga.bytes.layout.ByteArrayEndedBeforeSerializationCompleted
import com.splendo.kaluga.bluetooth.server.LocalCharacteristic.Permission
import com.splendo.kaluga.bluetooth.uuidFrom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationStrategy

internal typealias Notify = suspend (characteristic: LocalCharacteristic.Notifiable, device: ConnectedDevice, value: ByteArray) -> Boolean
internal typealias BuildDescriptor = (
    uuid: UUID,
) -> LocalDescriptorDSL?

/**
 * A [Characteristic] available from a [BluetoothServer]
 * @property wrapper the [com.splendo.kaluga.bluetooth.server.LocalCharacteristicWrapper] to access the platform characteristic
 */
sealed class LocalCharacteristic(val wrapper: LocalCharacteristicWrapper, override val service: LocalService) : Characteristic {

    /**
     * DSL for setting up a [LocalCharacteristic]
     */
    interface DSL {

        /**
         * Makes this [LocalCharacteristic] readable by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice]
         * Cannot be called if [readable], or [readableAlwaysSuccess] has been called before
         * @param encrypted `true` if reading from the characteristic should be encrypted. This will result in [Permission.READ_ENCRYPTION_REQUIRED].
         * Otherwise will add [Permission.READABLE]
         * @param onRead the function to call when reading from the characteristic.
         * This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice] and the offset of the data to read and should return a [GattResponse.ReadResponse]
         */
        fun readable(encrypted: Boolean = false, onRead: suspend LocalCharacteristic.(ConnectedDevice, Int) -> GattResponse.ReadResponse)

        /**
         * Makes this [LocalCharacteristic] readable by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice] to always return [GattResponse.ReadSuccess]
         * Cannot be called if [readable], or [readableAlwaysSuccess] has been called before
         * @param encrypted `true` if reading from the characteristic should be encrypted. This will result in [Permission.READ_ENCRYPTION_REQUIRED].
         * Otherwise will add [Permission.READABLE]
         * @param onRead the function to call when reading from the characteristic.
         * This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice] and the offset of the data to read and should return the [ByteArray] being read.
         */
        fun readableAlwaysSuccess(encrypted: Boolean = false, onRead: suspend LocalCharacteristic.(ConnectedDevice, Int) -> ByteArray) {
            readable(encrypted) { device, offset ->
                GattResponse.ReadSuccess(onRead(this, device, offset))
            }
        }

        /**
         * Makes this [LocalCharacteristic] readable by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice] to always return [GattResponse.ReadSuccess]
         * Cannot be called if [readable], or [readableAlwaysSuccess] has been called before
         * @param T the type of the data being read
         * @param encrypted `true` if reading from the characteristic should be encrypted. This will result in [Permission.READ_ENCRYPTION_REQUIRED].
         * Otherwise will add [Permission.READABLE]
         * @param serializationStrategy the [SerializationStrategy] to use to encode the [T] to a [ByteArray]
         * @param format the [BytesFormat] to use to encode the [T] to a [ByteArray]
         * @param onRead the function to call when reading from the characteristic.
         * This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice] and the offset of the data to read and should return the [T] being read.
         */
        fun <T> readableAlwaysSuccess(
            encrypted: Boolean = false,
            serializationStrategy: SerializationStrategy<T>,
            format: BytesFormat = BytesFormat,
            onRead: suspend LocalCharacteristic.(ConnectedDevice) -> T,
        ) {
            readable(encrypted) { device, offset ->
                GattResponse.ReadSuccess(onRead(device), offset, serializationStrategy, format)
            }
        }

        /**
         * Makes this [LocalCharacteristic] writable by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice]
         * Cannot be called if [writable] or [writableAlwaysSuccess] has been called before
         * @param properties the [CharacteristicProperty.Writable] of the characteristic. Must not be empty
         * @param encrypted `true` if reading from the characteristic should be encrypted. This will result in [Permission.WRITE_ENCRYPTION_REQUIRED].
         * Otherwise will add [Permission.WRITABLE]
         * @param onWrite the function to call when reading from the characteristic.
         * This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice], the [ByteArray] to write and the offset of the data to write and should return a [GattResponse.WriteResponse]
         */
        fun writable(
            properties: Set<CharacteristicProperty.Writable> = setOf(CharacteristicProperty.Write),
            encrypted: Boolean = false,
            onWrite: suspend LocalCharacteristic.(ConnectedDevice, ByteArray, Int) -> GattResponse.WriteResponse,
        )

        /**
         * Makes this [LocalCharacteristic] writable by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice]
         * Cannot be called if [writable] or [writableAlwaysSuccess] has been called before
         * @param T the type of the data being written
         * @param properties the [CharacteristicProperty.Writable] of the characteristic. Must not be empty
         * @param encrypted `true` if reading from the characteristic should be encrypted. This will result in [Permission.WRITE_ENCRYPTION_REQUIRED].
         * Otherwise will add [Permission.WRITABLE]
         * @param deserializationStrategy the [DeserializationStrategy] to use to decode the [ByteArray] being written to an instance of [T]
         * @param onFailedToWrite the function to call when writing to the characteristic fails.
         * This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice] and the exception that caused deserialization to fail and should return a [GattResponse.WriteResponse]
         * @param onWrite the function to call when reading from the characteristic.
         * This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice], and the [T] to write and should return a [GattResponse.WriteResponse].
         * If the data being written is split over multiple offsets, this will only be called when the data can be fully deserialized
         */
        fun <T> writable(
            properties: Set<CharacteristicProperty.Writable> = setOf(CharacteristicProperty.Write),
            encrypted: Boolean = false,
            deserializationStrategy: DeserializationStrategy<T>,
            format: BytesFormat = BytesFormat,
            onFailedToWrite: suspend LocalCharacteristic.(ConnectedDevice, Exception) -> GattResponse.WriteResponse = { _, _ -> GattResponse.ApplicationError(0x80) },
            onWrite: suspend LocalCharacteristic.(ConnectedDevice, T) -> GattResponse.WriteResponse,
        ) = writable(properties, encrypted, { format.decodeFromByteArray(deserializationStrategy, it) }, onFailedToWrite, onWrite)

        /**
         * Makes this [LocalCharacteristic] writable by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice]
         * Cannot be called if [writable] or [writableAlwaysSuccess] has been called before
         * @param T the type of the data being written
         * @param properties the [CharacteristicProperty.Writable] of the characteristic. Must not be empty
         * @param encrypted `true` if writing to the characteristic should be encrypted. This will result in [Permission.WRITE_ENCRYPTION_REQUIRED].
         * Otherwise will add [Permission.WRITABLE]
         * @param decode turns the [ByteArray] written so far into a [T]. It throws [ByteArrayEndedBeforeSerializationCompleted] while more of the value is still to be written,
         * and any other [Exception] for a value it rejects
         * @param onFailedToWrite the function to call when writing to the characteristic fails.
         * This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice] and the exception [decode] threw and should return a [GattResponse.WriteResponse]
         * @param onWrite the function to call when writing to the characteristic.
         * This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice], and the [T] to write and should return a [GattResponse.WriteResponse].
         * If the data being written is split over multiple offsets, this will only be called once [decode] accepts the data written so far
         */
        fun <T> writable(
            properties: Set<CharacteristicProperty.Writable> = setOf(CharacteristicProperty.Write),
            encrypted: Boolean = false,
            decode: (ByteArray) -> T,
            onFailedToWrite: suspend LocalCharacteristic.(ConnectedDevice, Exception) -> GattResponse.WriteResponse = { _, _ -> GattResponse.ApplicationError(0x80) },
            onWrite: suspend LocalCharacteristic.(ConnectedDevice, T) -> GattResponse.WriteResponse,
        ) {
            val cache = mutableMapOf<ConnectedDevice, ByteArray>()
            writable(properties, encrypted) { device, value, offset ->
                val currentCache = cache.remove(device) ?: byteArrayOf()
                val valueToDeserialize = when (offset) {
                    0 -> {
                        value
                    }

                    currentCache.size -> {
                        currentCache + value
                    }

                    else -> null
                }
                valueToDeserialize?.let {
                    try {
                        onWrite(device, decode(it))
                    } catch (_: ByteArrayEndedBeforeSerializationCompleted) {
                        cache[device] = valueToDeserialize
                        GattResponse.WriteSuccess.Acknowledged
                    } catch (e: Exception) {
                        onFailedToWrite(device, e)
                    }
                } ?: GattResponse.InvalidOffset
            }
        }

        /**
         * Makes this [LocalCharacteristic] writable by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice] and always responds with [GattResponse.WriteSuccess.Acknowledged]
         * Cannot be called if [writable] or [writableAlwaysSuccess] has been called before
         * @param properties the [CharacteristicProperty.Writable] of the characteristic. Must not be empty
         * @param encrypted `true` if reading from the characteristic should be encrypted. This will result in [Permission.WRITE_ENCRYPTION_REQUIRED].
         * Otherwise will add [Permission.WRITABLE]
         * @param onWrite the function to call when reading from the characteristic.
         * This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice], the [ByteArray] to write and the offset of the data to write
         */
        fun writableAlwaysSuccess(
            properties: Set<CharacteristicProperty.Writable> = setOf(CharacteristicProperty.Write),
            encrypted: Boolean = false,
            onWrite: suspend LocalCharacteristic.(ConnectedDevice, ByteArray, Int) -> Unit,
        ) {
            writable(properties, encrypted) { device, value, offset ->
                onWrite(device, value, offset)
                GattResponse.WriteSuccess.Acknowledged
            }
        }

        /**
         * Makes this [LocalCharacteristic] writable by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice] and always responds with [GattResponse.WriteSuccess.Acknowledged]
         * Cannot be called if [writable] or [writableAlwaysSuccess] has been called before
         * @param T the type of the data being written
         * @param properties the [CharacteristicProperty.Writable] of the characteristic. Must not be empty
         * @param encrypted `true` if reading from the characteristic should be encrypted. This will result in [Permission.WRITE_ENCRYPTION_REQUIRED].
         * Otherwise will add [Permission.WRITABLE]
         * @param deserializationStrategy the [DeserializationStrategy] to use to decode the [ByteArray] being written to an instance of [T]
         * @param onWrite the function to call when reading from the characteristic.
         * This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice], and the [T] to write.
         * If the data being written is split over multiple offsets, this will only be called when the data can be fully deserialized
         */
        fun <T> writableAlwaysSuccess(
            properties: Set<CharacteristicProperty.Writable> = setOf(CharacteristicProperty.Write),
            encrypted: Boolean = false,
            deserializationStrategy: DeserializationStrategy<T>,
            format: BytesFormat = BytesFormat,
            onWrite: suspend LocalCharacteristic.(ConnectedDevice, T) -> Unit,
        ) = writable(
            properties,
            encrypted,
            deserializationStrategy,
            format,
            { _, _ -> GattResponse.WriteSuccess.Acknowledged },
        ) { device, value ->
            onWrite(device, value)
            GattResponse.WriteSuccess.Acknowledged
        }

        /**
         * Makes this [LocalCharacteristic] a [LocalCharacteristic.Notifiable]
         * This method can only be called once.
         * @param properties the [CharacteristicProperty.Notifiable] of the characteristic. Must not be empty
         * @param encrypted `true` if subscribing to the characteristic should be encrypted.
         * @param onSubscribe the function to call when subscribing to the characteristic. This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice] that subscribed
         * @param onUnsubscribe the function to call when unsubscribing from the characteristic. This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice] that unsubscribed
         */
        fun notifiable(
            properties: Set<CharacteristicProperty.Notifiable> = setOf(CharacteristicProperty.Notify),
            encrypted: Boolean = false,
            onSubscribe: Notifiable.(ConnectedDevice) -> Unit,
            onUnsubscribe: Notifiable.(ConnectedDevice) -> Unit,
        )

        /**
         * Adds a [LocalDescriptor] to the characteristic being built
         * This is not supported on iOS and will be ignored there.
         * @param uuid the [UUID] of the [LocalDescriptor] to add
         * @param descriptor the [LocalDescriptor.DSL] to use to set up the [LocalDescriptor]
         */
        fun descriptor(uuid: UUID, descriptor: LocalDescriptor.DSL.() -> Unit)

        /**
         * Adds a [LocalDescriptor] to the characteristic being built
         * This is not supported on iOS and will be ignored there.
         * @param uuidString string of the [UUID] of the [LocalDescriptor] to add
         * @param descriptor the [LocalDescriptor.DSL] to use to set up the [LocalDescriptor]
         * @throws com.splendo.kaluga.bluetooth.UUIDException if [uuidString] is not a valid [UUID]
         */
        fun descriptor(uuidString: String, descriptor: LocalDescriptor.DSL.() -> Unit) {
            descriptor(uuidFrom(uuidString), descriptor)
        }

        /**
         * Sets up notification to notify all [com.splendo.kaluga.bluetooth.server.ConnectedDevice] of changes to this [LocalCharacteristic] whenever a [Trigger] fires
         * @param [Trigger] the type of the Trigger that will cause the notification.
         */
        class NotificationDSL<Trigger> internal constructor(
            val dsl: DSL,
            val onSubscribe: Notifiable.(ConnectedDevice, (Trigger.() -> ByteArray)) -> Unit,
            val onUnsubscribe: Notifiable.(ConnectedDevice) -> Unit,
        ) {
            /**
             * Makes this [LocalCharacteristic] a [LocalCharacteristic.Notifiable]
             * and automatically sends a [ByteArray] notification upon [Trigger]
             * This method can only be called once.
             * @param properties the [CharacteristicProperty.Notifiable] of the characteristic. Must not be empty
             * @param encrypted `true` if subscribing to the characteristic should be encrypted.
             * @param toByteArray method to convert the [Trigger] to a [ByteArray]
             */
            fun triggerNotification(
                properties: Set<CharacteristicProperty.Notifiable> = setOf(CharacteristicProperty.Notify),
                encrypted: Boolean = false,
                toByteArray: Trigger.() -> ByteArray,
            ) {
                dsl.notifiable(
                    properties,
                    encrypted,
                    onSubscribe = { device ->
                        onSubscribe(device, toByteArray)
                    },
                    onUnsubscribe = onUnsubscribe,
                )
            }

            /**
             * Makes this [LocalCharacteristic] a [LocalCharacteristic.Notifiable]
             * and automatically sends a [ByteArray] notification upon [Trigger]
             * This method can only be called once.
             * @param properties the [CharacteristicProperty.Notifiable] of the characteristic. Must not be empty
             * @param encrypted `true` if subscribing to the characteristic should be encrypted.
             * @param serializationStrategy the [SerializationStrategy] to use to encode the [Trigger] to a [ByteArray]
             * @param format the [BytesFormat] to use to encode the [Trigger] to a [ByteArray]
             */
            fun triggerNotification(
                properties: Set<CharacteristicProperty.Notifiable> = setOf(CharacteristicProperty.Notify),
                encrypted: Boolean = false,
                serializationStrategy: SerializationStrategy<Trigger>,
                format: BytesFormat = BytesFormat,
            ) = triggerNotification(properties, encrypted) {
                format.encodeToByteArray(serializationStrategy, this)
            }
        }

        /**
         * Collects a [Flow] of [T] and notifies any subscribed [com.splendo.kaluga.bluetooth.server.ConnectedDevice] of any changes.
         * Results in a call to [notifiable] that may only be called once
         * @param T the type of the data being collected
         * @param scope the [CoroutineScope] to use to collect the [Flow]
         * @param started the [SharingStarted] to use to collect the [Flow]
         * @param replay the number of values to replay to new subscribers
         * @param notification the [NotificationDSL] to use to set up notification
         */
        fun <T> Flow<T>.collectTo(scope: CoroutineScope, started: SharingStarted, replay: Int = 0, notification: NotificationDSL<T>.() -> Unit) {
            val sharedFlow = shareIn(scope, started, replay)
            sharedFlow.collectTo(scope, notification)
        }

        /**
         * Collects a [SharedFlow] of [T] and notifies any subscribed [com.splendo.kaluga.bluetooth.server.ConnectedDevice] of any changes.
         * Results in a call to [notifiable] that may only be called once
         * @param T the type of the data being collected
         * @param scope the [CoroutineScope] to use to collect the [Flow]
         * @param notification the [NotificationDSL] to use to set up notification
         */
        fun <T> SharedFlow<T>.collectTo(scope: CoroutineScope, notification: NotificationDSL<T>.() -> Unit) {
            val observingJobs = concurrentMutableMapOf<ConnectedDevice, Job>()
            NotificationDSL(
                this@DSL,
                onSubscribe = { device, toByteArray ->
                    observingJobs[device] = scope.launch {
                        map { it.toByteArray() }.collect { value ->
                            notify(device, value)
                        }
                    }
                },
                onUnsubscribe = { device ->
                    observingJobs.remove(device)?.cancel()
                },
            ).apply(notification)
        }

        /**
         * Collects a [StateFlow] of [T] and notifies any subscribed [com.splendo.kaluga.bluetooth.server.ConnectedDevice] of any changes.
         * Results in a call to [notifiable] that may only be called once
         * @param T the type of the data being collected
         * @param scope the [CoroutineScope] to use to collect the [Flow]
         * @param notification the [NotificationDSL] to use to set up notification
         */
        fun <T> StateFlow<T>.collectTo(scope: CoroutineScope, notification: NotificationDSL<T>.() -> Unit) {
            val hasStarted = EmptyCompletableDeferred()
            NotificationDSL(
                this@DSL,
                onSubscribe = { device, toByteArray ->
                    // We only know the Characteristic on first subscription, so this is the point at which to collect the state flow
                    if (hasStarted.complete(Unit)) {
                        scope.launch {
                            map { it.toByteArray() }.collect(this@NotificationDSL)
                        }
                    } else {
                        // If scope already launched, then the subscription will have missed the initial value. So report it immediately
                        scope.launch {
                            notify(device, value.toByteArray())
                        }
                    }
                },
                onUnsubscribe = {},
            ).apply(notification)
        }

        /**
         * Consumes a [ReceiveChannel] of [T] and notifies any subscribed [com.splendo.kaluga.bluetooth.server.ConnectedDevice] of any changes.
         * Results in a call to [notifiable] that may only be called once
         * @param T the type of the data being collected
         * @param scope the [CoroutineScope] to use to collect the [Flow]
         * @param notification the [NotificationDSL] to use to set up notification
         */
        fun <T> ReceiveChannel<T>.consumeTo(scope: CoroutineScope, notification: NotificationDSL<T>.() -> Unit) {
            val hasStarted = EmptyCompletableDeferred()
            NotificationDSL(
                this@DSL,
                onSubscribe = { device, toByteArray ->
                    // We only know the Characteristic on first subscription, so this is the point at which to collect the state flow
                    if (hasStarted.complete(Unit)) {
                        scope.launch {
                            consumeEach { value ->
                                notify(device, value.toByteArray())
                            }
                        }
                    }
                },
                onUnsubscribe = {},
            ).apply(notification)
        }
    }

    /**
     * The permissions this characteristic gives to [com.splendo.kaluga.bluetooth.server.ConnectedDevice]
     */
    enum class Permission {

        /**
         * The characteristic can be read by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice]
         */
        READABLE,

        /**
         * The characteristic can be written to by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice]
         */
        WRITABLE,

        /**
         * The characteristic can be read by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice] if an encrypted connection has been established
         */
        READ_ENCRYPTION_REQUIRED,

        /**
         * The characteristic can be written to by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice] if an encrypted connection has been established
         */
        WRITE_ENCRYPTION_REQUIRED,
    }

    /**
     * A [LocalCharacteristic] that cannot be observed
     */
    class Static internal constructor(wrapper: LocalCharacteristicWrapper, service: LocalService, buildDescriptors: Static.() -> List<LocalDescriptor>) :
        LocalCharacteristic(wrapper, service) {
        override val descriptors: List<LocalDescriptor> = buildDescriptors().also { descriptors ->
            descriptors.forEach { wrapper.addDescriptor(it.wrapper) }
        }
    }

    /**
     * A [LocalCharacteristic] that can be observed
     */
    class Notifiable internal constructor(
        wrapper: LocalCharacteristicWrapper,
        service: LocalService,
        private val notify: Notify,
        private val onSubscribe: Notifiable.(ConnectedDevice) -> Unit,
        private val onUnsubscribe: Notifiable.(ConnectedDevice) -> Unit,
        buildDescriptors: Notifiable.() -> List<LocalDescriptor>,
    ) : LocalCharacteristic(wrapper, service),
        FlowCollector<ByteArray> {

        private val _subscribedDevices = MutableStateFlow(emptyList<ConnectedDevice>())

        /**
         * A [StateFlow] of all [com.splendo.kaluga.bluetooth.server.ConnectedDevice] that have subscribed to this [LocalCharacteristic.Notifiable]
         */
        val subscribedDevices = _subscribedDevices.asStateFlow()
        override val descriptors: List<LocalDescriptor> = buildDescriptors()

        /**
         * Notifies a [com.splendo.kaluga.bluetooth.server.ConnectedDevice] that that the data changed to [value], as a
         * notification or an indication, whichever it enabled.
         * Suspends until the value is sent: on Android until the device confirmed an indication, or the stack sent a
         * notification; on Apple until CoreBluetooth took it, as CoreBluetooth reports no confirmation.
         * @param device the [com.splendo.kaluga.bluetooth.server.ConnectedDevice] that should be notified
         * @param value the new data
         * @return `true` if the value was sent, `false` if it was not: the device is not subscribed or unsubscribed
         * meanwhile, as at a disconnect, the platform refused it, or on Android an indication was not confirmed within
         * the ATT transaction timeout of 30 seconds
         */
        suspend fun notify(device: ConnectedDevice, value: ByteArray): Boolean = subscribedDevices.map { devices ->
            devices.find { it == device }
        }.distinctUntilChanged().transformLatest { device ->
            emit(device?.let { notify(this@Notifiable, device, value) } ?: false)
        }.first()

        /**
         * Notifies a [com.splendo.kaluga.bluetooth.server.ConnectedDevice] that that the data changed to [notification]
         * @param Notification the type of the data to notify
         * @param device the [com.splendo.kaluga.bluetooth.server.ConnectedDevice] that should be notified
         * @param notification the new data
         * @param toByteArray method to convert the [Notification] to a [ByteArray]
         * @return `true` if the notification was successful, `false` otherwise
         */
        suspend fun <Notification> notify(device: ConnectedDevice, notification: Notification, toByteArray: Notification.() -> ByteArray): Boolean =
            notify(device, notification.toByteArray())

        /**
         * Notifies a [com.splendo.kaluga.bluetooth.server.ConnectedDevice] that that the data changed to [notification]
         * @param Notification the type of the data to notify
         * @param device the [com.splendo.kaluga.bluetooth.server.ConnectedDevice] that should be notified
         * @param notification the new data
         * @param serializationStrategy the [SerializationStrategy] to use to encode the [Notification] to a [ByteArray]
         * @param format the [BytesFormat] to use to encode the [Notification] to a [ByteArray]
         * @return `true` if the notification was successful, `false` otherwise
         */
        suspend fun <Notification> notify(
            device: ConnectedDevice,
            notification: Notification,
            serializationStrategy: SerializationStrategy<Notification>,
            format: BytesFormat = BytesFormat,
        ): Boolean = notify(device, format.encodeToByteArray(serializationStrategy, notification))

        /**
         * Notifies a [com.splendo.kaluga.bluetooth.server.ConnectedDevice] that that the data changed to [notification]
         * @param Notification the type of the data to notify
         * @param device the [com.splendo.kaluga.bluetooth.server.ConnectedDevice] that should be notified
         * @param notification the new data
         * @param format the [BytesFormat] to use to encode the [Notification] to a [ByteArray]
         * @return `true` if the notification was successful, `false` otherwise
         */
        suspend inline fun <reified Notification> notify(device: ConnectedDevice, notification: Notification, format: BytesFormat = BytesFormat): Boolean =
            notify(device, format.encodeToByteArray(format.serializer(), notification))

        /**
         * Notifies all [com.splendo.kaluga.bluetooth.server.ConnectedDevice] currently subscribed that that the data changed to [value]
         * @param value the new data
         * @return `true` if the value was sent to all [com.splendo.kaluga.bluetooth.server.ConnectedDevice], `false` otherwise;
         * see [notify] for when a value counts as sent
         */
        suspend fun notifyAll(value: ByteArray): Boolean {
            var result = true
            for (device in subscribedDevices.value) {
                // `and` (non-short-circuit) so every device is notified, but the result is `true` only
                // when the notification succeeded for all of them.
                result = result and notify(device, value)
            }
            return result
        }

        /**
         * Notifies all [com.splendo.kaluga.bluetooth.server.ConnectedDevice] currently subscribed that that the data changed to [notification]
         * @param Notification the type of the data to notify
         * @param notification the new data
         * @param toByteArray method to convert the [Notification] to a [ByteArray]
         * @return `true` if the notification was successfully sent to all [com.splendo.kaluga.bluetooth.server.ConnectedDevice], `false` otherwise
         */
        suspend fun <Notification> notifyAll(notification: Notification, toByteArray: Notification.() -> ByteArray): Boolean = notifyAll(notification.toByteArray())

        /**
         * Notifies all [com.splendo.kaluga.bluetooth.server.ConnectedDevice] currently subscribed that that the data changed to [notification]
         * @param Notification the type of the data to notify
         * @param notification the new data
         * @param serializationStrategy the [SerializationStrategy] to use to encode the [Notification] to a [ByteArray]
         * @param format the [BytesFormat] to use to encode the [Notification] to a [ByteArray]
         * @return `true` if the notification was successfully sent to all [com.splendo.kaluga.bluetooth.server.ConnectedDevice], `false` otherwise
         */
        suspend fun <Notification> notifyAll(notification: Notification, serializationStrategy: SerializationStrategy<Notification>, format: BytesFormat = BytesFormat): Boolean =
            notifyAll(format.encodeToByteArray(serializationStrategy, notification))

        /**
         * Notifies all [com.splendo.kaluga.bluetooth.server.ConnectedDevice] currently subscribed that that the data changed to [notification]
         * @param Notification the type of the data to notify
         * @param notification the new data
         * @param format the [BytesFormat] to use to encode the [Notification] to a [ByteArray]
         * @return `true` if the notification was successfully sent to all [com.splendo.kaluga.bluetooth.server.ConnectedDevice], `false` otherwise
         */
        suspend inline fun <reified Notification> notifyAll(notification: Notification, format: BytesFormat = BytesFormat): Boolean =
            notifyAll(format.encodeToByteArray(format.serializer(), notification))

        override suspend fun emit(value: ByteArray) {
            notifyAll(value)
        }

        /**
         * Subscribes a [com.splendo.kaluga.bluetooth.server.ConnectedDevice] to this characteristic, as a connected central would.
         * A device is subscribed once: subscribing it again, as a central that enables notifications twice or
         * notifications and then indications does, does not call `onSubscribe` again.
         * @param device the [com.splendo.kaluga.bluetooth.server.ConnectedDevice] that subscribed
         */
        fun subscribe(device: ConnectedDevice) {
            var added = false
            _subscribedDevices.update { devices ->
                added = device !in devices
                if (added) devices + device else devices
            }
            if (added) onSubscribe(device)
        }
        internal fun unsubscribe(device: ConnectedDevice) {
            var removed = false
            _subscribedDevices.update { devices ->
                removed = device in devices
                if (removed) devices - device else devices
            }
            if (removed) onUnsubscribe(device)
        }

        internal fun unsubscribeAll() {
            subscribedDevices.value.forEach(::unsubscribe)
        }
    }

    override val uuid: UUID = wrapper.uuid
    override val properties: Set<CharacteristicProperty> = wrapper.properties

    /**
     * The list of [LocalDescriptor] available for this characteristic
     */
    abstract override val descriptors: List<LocalDescriptor>

    /**
     * The set of [Permission] of this characteristic.
     */
    val permissions: Set<Permission> = wrapper.permissions
}

internal class LocalCharacteristicDSL(
    val uuid: UUID,
    private val notify: Notify,
    private val registerCharacteristicReadAction: LocalCharacteristicRegisterReadAction,
    private val registerCharacteristicWriteAction: LocalCharacteristicRegisterWriteAction,
    private val registerSubscriptionActions: NotifiableRegisterSubscription,
    private val buildDescriptor: BuildDescriptor,
) : LocalCharacteristic.DSL {

    val properties = mutableSetOf<CharacteristicProperty>()
    var encryptedNotification = false
    val permissions = mutableSetOf<Permission>()

    private var readAction: (suspend LocalCharacteristic.(ConnectedDevice, Int) -> GattResponse.ReadResponse)? = null
    private var writeAction: (suspend LocalCharacteristic.(ConnectedDevice, ByteArray, Int) -> GattResponse.WriteResponse)? = null
    private var subscriptionActions: Pair<LocalCharacteristic.Notifiable.(ConnectedDevice) -> Unit, LocalCharacteristic.Notifiable.(ConnectedDevice) -> Unit>? = null
    protected val descriptorBuilders = mutableListOf<LocalDescriptorDSL>()

    override fun readable(encrypted: Boolean, onRead: suspend LocalCharacteristic.(ConnectedDevice, Int) -> GattResponse.ReadResponse) {
        require(readAction == null) { "Read already set" }
        properties.add(CharacteristicProperty.Read)
        permissions.add(if (encrypted) Permission.READ_ENCRYPTION_REQUIRED else Permission.READABLE)
        readAction = onRead
    }

    override fun writable(
        properties: Set<CharacteristicProperty.Writable>,
        encrypted: Boolean,
        onWrite: suspend LocalCharacteristic.(ConnectedDevice, ByteArray, Int) -> GattResponse.WriteResponse,
    ) {
        require(writeAction == null) { "Write already set" }
        require(properties.isNotEmpty()) { "properties cannot be empty" }
        this.properties.addAll(properties)
        permissions.add(if (encrypted) Permission.WRITE_ENCRYPTION_REQUIRED else Permission.WRITABLE)
        writeAction = onWrite
    }

    override fun notifiable(
        properties: Set<CharacteristicProperty.Notifiable>,
        encrypted: Boolean,
        onSubscribe: LocalCharacteristic.Notifiable.(ConnectedDevice) -> Unit,
        onUnsubscribe: LocalCharacteristic.Notifiable.(ConnectedDevice) -> Unit,
    ) {
        require(subscriptionActions == null) { "Notifiable already set" }
        this.properties.addAll(properties)
        encryptedNotification = encrypted
        subscriptionActions = onSubscribe to onUnsubscribe
    }

    override fun descriptor(uuid: UUID, descriptor: LocalDescriptor.DSL.() -> Unit) {
        require(descriptorBuilders.none { it.uuid == uuid }) { "Descriptor $uuid already declared" }
        buildDescriptor(uuid)?.let {
            descriptorBuilders.add(it.apply(descriptor))
        }
    }

    fun build(forService: LocalService, wrapperBuilder: LocalServiceWrapperBuilder): LocalCharacteristic {
        val characteristic = subscriptionActions?.let { (onSubscribe, onUnsubscribe) ->
            LocalCharacteristic.Notifiable(
                wrapperBuilder.createCharacteristic(uuid, properties, encryptedNotification, permissions),
                forService,
                notify,
                onSubscribe,
                onUnsubscribe,
            ) {
                forService.wrapper.addCharacteristic(wrapper)
                registerSubscriptionActions(encryptedNotification)
                descriptorBuilders.mapNotNull { descriptorBuilder ->
                    descriptorBuilder.build(this, wrapperBuilder)
                        .takeIf { it.uuid != Descriptor.CLIENT_CHARACTERISTIC_CONFIGURATION_DESCRIPTOR }
                }
            }
        } ?: LocalCharacteristic.Static(
            wrapperBuilder.createCharacteristic(uuid, properties, false, permissions),
            forService,
        ) {
            forService.wrapper.addCharacteristic(wrapper)
            descriptorBuilders.map { it.build(this, wrapperBuilder) }
        }

        readAction?.let { onRead ->
            registerCharacteristicReadAction(characteristic, onRead)
        }
        writeAction?.let { onWrite ->
            registerCharacteristicWriteAction(characteristic, onWrite)
        }

        return characteristic
    }
}

/**
 * Accessor to the platform level Local Bluetooth characteristic.
 *
 * Implemented per platform by `DefaultLocalCharacteristicWrapper` (wrapping the framework
 * characteristic) and mockable in tests.
 */
expect interface LocalCharacteristicWrapper {
    val uuid: UUID
    val properties: Set<CharacteristicProperty>
    val permissions: Set<Permission>

    /**
     * Adds a [LocalDescriptorWrapper] to the characteristic
     */
    fun addDescriptor(descriptor: LocalDescriptorWrapper)
}

/**
 * Makes this [LocalCharacteristic] readable by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice] to always return [GattResponse.ReadSuccess]
 * Cannot be called if [LocalCharacteristic.DSL.readable], or [LocalCharacteristic.DSL.readableAlwaysSuccess] has been called before
 * @param T the type of the data being read
 * @param encrypted `true` if reading from the characteristic should be encrypted. This will result in [Permission.READ_ENCRYPTION_REQUIRED].
 * Otherwise will add [Permission.READABLE]
 * @param format the [BytesFormat] to use to encode the [T] to a [ByteArray]
 * @param onRead the function to call when reading from the characteristic.
 * This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice] and the offset of the data to read and should return the [T] being read.
 */
inline fun <reified T : Any> LocalCharacteristic.DSL.readableAlwaysSuccess(
    encrypted: Boolean = false,
    format: BytesFormat = BytesFormat,
    noinline onRead: suspend LocalCharacteristic.(ConnectedDevice) -> T,
) = readableAlwaysSuccess(encrypted, format.serializer<T>(), format, onRead)

/**
 * Makes this [LocalCharacteristic] writable by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice]
 * Cannot be called if [writable] has been called before
 * @param T the type of the data being written
 * @param properties the [CharacteristicProperty.Writable] of the characteristic. Must not be empty
 * @param encrypted `true` if reading from the characteristic should be encrypted. This will result in [Permission.WRITE_ENCRYPTION_REQUIRED].
 * Otherwise will add [Permission.WRITABLE]
 * @param onFailedToWrite the function to call when writing to the characteristic fails.
 * This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice] and the exception that caused deserialization to fail and should return a [GattResponse.WriteResponse]
 * @param onWrite the function to call when reading from the characteristic.
 * This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice], and the [T] to write and should return a [GattResponse.WriteResponse].
 * If the data being written is split over multiple offsets, this will only be called when the data can be fully deserialized
 */
inline fun <reified T : Any> LocalCharacteristic.DSL.writable(
    properties: Set<CharacteristicProperty.Writable> = setOf(CharacteristicProperty.Write),
    encrypted: Boolean = false,
    format: BytesFormat = BytesFormat,
    noinline onFailedToWrite: suspend LocalCharacteristic.(ConnectedDevice, Exception) -> GattResponse.WriteResponse = { _, _ -> GattResponse.ApplicationError(0x80) },
    noinline onWrite: suspend LocalCharacteristic.(ConnectedDevice, T) -> GattResponse.WriteResponse,
) = writable(properties, encrypted, format.serializer<T>(), format, onFailedToWrite, onWrite)

/**
 * Makes this [LocalCharacteristic] writable by a [com.splendo.kaluga.bluetooth.server.ConnectedDevice] and always responds with [GattResponse.WriteSuccess.Acknowledged]
 * Cannot be called if [writable] has been called before
 * @param T the type of the data being written
 * @param properties the [CharacteristicProperty.Writable] of the characteristic. Must not be empty
 * @param encrypted `true` if reading from the characteristic should be encrypted. This will result in [Permission.WRITE_ENCRYPTION_REQUIRED].
 * Otherwise will add [Permission.WRITABLE]
 * @param onWrite the function to call when reading from the characteristic.
 * This contains the [com.splendo.kaluga.bluetooth.server.ConnectedDevice], and the [T] to write.
 * If the data being written is split over multiple offsets, this will only be called when the data can be fully deserialized
 */
inline fun <reified T : Any> LocalCharacteristic.DSL.writableAlwaysSuccess(
    properties: Set<CharacteristicProperty.Writable> = setOf(CharacteristicProperty.Write),
    encrypted: Boolean = false,
    format: BytesFormat = BytesFormat,
    noinline onWrite: suspend LocalCharacteristic.(ConnectedDevice, T) -> Unit,
) = writableAlwaysSuccess(properties, encrypted, format.serializer<T>(), format, onWrite)

/**
 * Makes this [LocalCharacteristic] a [LocalCharacteristic.Notifiable]
 * and automatically sends the [ByteArray] as a notification
 * This method can only be called once.
 * @param properties the [CharacteristicProperty.Notifiable] of the characteristic. Must not be empty
 * @param encrypted `true` if subscribing to the characteristic should be encrypted.
 */
fun LocalCharacteristic.DSL.NotificationDSL<ByteArray>.triggerNotification(
    properties: Set<CharacteristicProperty.Notifiable> = setOf(CharacteristicProperty.Notify),
    encrypted: Boolean = false,
) = triggerNotification(properties, encrypted) { this }

/**
 * Makes this [LocalCharacteristic] a [LocalCharacteristic.Notifiable]
 * and automatically sends a [ByteArray] notification upon [Trigger]
 * This method can only be called once.
 * @param Trigger the type of the data being collected
 * @param properties the [CharacteristicProperty.Notifiable] of the characteristic. Must not be empty
 * @param encrypted `true` if subscribing to the characteristic should be encrypted.
 * @param format the [BytesFormat] to use to encode the [Trigger] to a [ByteArray]
 */
inline fun <reified Trigger> LocalCharacteristic.DSL.NotificationDSL<Trigger>.triggerNotification(
    properties: Set<CharacteristicProperty.Notifiable> = setOf(CharacteristicProperty.Notify),
    encrypted: Boolean = false,
    format: BytesFormat = BytesFormat,
) = triggerNotification(properties, encrypted, format.serializer<Trigger>(), format)
