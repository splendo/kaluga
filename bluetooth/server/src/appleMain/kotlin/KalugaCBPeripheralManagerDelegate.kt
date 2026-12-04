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

import com.splendo.kaluga.base.utils.EmptyCompletableDeferred
import com.splendo.kaluga.base.utils.complete
import com.splendo.kaluga.base.utils.toNSData
import com.splendo.kaluga.base.utils.typedList
import com.splendo.kaluga.bluetooth.GattResponse
import com.splendo.kaluga.bluetooth.asBytes
import com.splendo.kaluga.logging.Logger
import com.splendo.kaluga.logging.debug
import com.splendo.kaluga.logging.info
import com.splendo.kaluga.logging.warn
import kotlinx.atomicfu.locks.reentrantLock
import kotlinx.atomicfu.locks.withLock
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import platform.CoreBluetooth.CBATTRequest
import platform.CoreBluetooth.CBCentral
import platform.CoreBluetooth.CBCharacteristic
import platform.CoreBluetooth.CBPeripheralManager
import platform.CoreBluetooth.CBPeripheralManagerDelegateProtocol
import platform.CoreBluetooth.CBPeripheralManagerStatePoweredOn
import platform.CoreBluetooth.CBService
import platform.Foundation.NSError
import platform.darwin.NSObject
import kotlin.coroutines.CoroutineContext

private const val TAG = "KalugaCBPeripheralManagerDelegate"
private const val MAX_ATTRIBUTE_LENGTH = 512

class KalugaCBPeripheralManagerDelegate(private val logger: Logger, handlingContext: CoroutineContext) :
    NSObject(),
    CBPeripheralManagerDelegateProtocol {

    data class ServiceAdded(val service: CBService, val success: Boolean)

    private val _isEnabled = MutableSharedFlow<Boolean>(replay = 1)
    val isEnabled = _isEnabled.asSharedFlow()

    // Without replay: adding a service again would otherwise be answered by the report of the add before it.
    private val _serviceAdded = MutableSharedFlow<ServiceAdded>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val serviceAdded = _serviceAdded.asSharedFlow()

    private var didStartAdvertising = CompletableDeferred<Boolean>()
    fun resetAdvertising(): Deferred<Boolean> {
        didStartAdvertising.complete(false)
        didStartAdvertising = CompletableDeferred()
        return didStartAdvertising
    }

    private var available = EmptyCompletableDeferred()
    fun resetAvailable(): Deferred<Unit> {
        if (available.isCompleted) {
            available = CompletableDeferred()
        }
        return available
    }

    private val lock = reentrantLock()

    private val readActions = mutableMapOf<AttributeIdentity, suspend (ConnectedDevice, Int) -> GattResponse.ReadResponse>()
    private val writeActions = mutableMapOf<AttributeIdentity, suspend (ConnectedDevice, ByteArray, Int) -> GattResponse.WriteResponse>()
    private val subscribeActions = mutableMapOf<AttributeIdentity, (ConnectedDevice) -> Unit>()
    private val unsubscribeActions = mutableMapOf<AttributeIdentity, (ConnectedDevice) -> Unit>()

    private val handlingScope = CoroutineScope(handlingContext + CoroutineName("CBPeripheralManagerDelegate"))

    fun registerReadAction(characteristic: LocalCharacteristic, onRead: suspend LocalCharacteristic.(ConnectedDevice, Int) -> GattResponse.ReadResponse) = lock.withLock {
        val identifier = characteristic.wrapper.identity
        if (readActions.contains(identifier)) {
            logger.warn(TAG) { "Read action for $identifier was already set. Ignoring" }
        } else {
            readActions[identifier] = { device, offset -> characteristic.onRead(device, offset) }
        }
    }

    fun registerWriteAction(characteristic: LocalCharacteristic, onWrite: suspend LocalCharacteristic.(ConnectedDevice, ByteArray, Int) -> GattResponse.WriteResponse) =
        lock.withLock {
            val identifier = characteristic.wrapper.identity
            if (writeActions.contains(identifier)) {
                logger.warn(TAG) { "Write action for $identifier was already set. Ignoring" }
            } else {
                writeActions[identifier] = { device, offset, value -> characteristic.onWrite(device, offset, value) }
            }
        }

    fun registerSubscriptionActions(characteristic: LocalCharacteristic.Notifiable) = lock.withLock {
        val identifier = characteristic.wrapper.identity
        when {
            subscribeActions.contains(identifier) -> logger.warn(TAG) { "Subscribe action for $identifier was already set. Ignoring" }

            unsubscribeActions.contains(identifier) -> logger.warn(TAG) { "Unsubscribe action for $identifier was already set. Ignoring" }

            else -> {
                subscribeActions[identifier] = { device -> characteristic.subscribe(device) }
                unsubscribeActions[identifier] = { device -> characteristic.unsubscribe(device) }
            }
        }
    }

    fun removeService(service: LocalService) {
        service.includedServices.forEach(::removeService)
        lock.withLock {
            service.characteristics.forEach { characteristic ->
                val identifier = characteristic.wrapper.identity
                readActions.remove(identifier)
                writeActions.remove(identifier)
                subscribeActions.remove(identifier)
                unsubscribeActions.remove(identifier)
            }
        }
    }

    fun removeAllServices() = lock.withLock {
        readActions.clear()
        writeActions.clear()
        subscribeActions.clear()
        unsubscribeActions.clear()
    }

    override fun peripheralManagerDidUpdateState(peripheral: CBPeripheralManager) {
        _isEnabled.tryEmit(peripheral.state == CBPeripheralManagerStatePoweredOn)
    }

    override fun peripheralManager(peripheral: CBPeripheralManager, didAddService: CBService, error: NSError?) {
        handleServiceAdded(didAddService, error == null)
    }

    internal fun handleServiceAdded(service: CBService, success: Boolean) {
        _serviceAdded.tryEmit(ServiceAdded(service, success))
    }

    /**
     * Asks [add] to add the service of [identity] and waits for the platform's report of it.
     * @return whether the platform added it
     */
    internal suspend fun addService(identity: AttributeIdentity, add: () -> Unit): Boolean = coroutineScope {
        // Undispatched, so it listens before the add goes out and cannot miss its report.
        val response = async(start = CoroutineStart.UNDISPATCHED) {
            serviceAdded.mapNotNull { (added, success) -> success.takeIf { CBServiceIdentity(added) == identity } }.first()
        }
        add()
        response.await()
    }

    @ObjCSignatureOverride
    override fun peripheralManager(peripheral: CBPeripheralManager, central: CBCentral, didSubscribeToCharacteristic: CBCharacteristic) {
        subscribeActions[CBCharacteristicIdentity(didSubscribeToCharacteristic)]?.let { onSubscribe ->
            handlingScope.launch {
                onSubscribe(DefaultConnectedDevice(central))
            }
        }
    }

    @ObjCSignatureOverride
    override fun peripheralManager(peripheral: CBPeripheralManager, central: CBCentral, didUnsubscribeFromCharacteristic: CBCharacteristic) {
        unsubscribeActions[CBCharacteristicIdentity(didUnsubscribeFromCharacteristic)]?.let { onUnsubscribe ->
            handlingScope.launch {
                onUnsubscribe(DefaultConnectedDevice(central))
            }
        }
    }

    override fun peripheralManager(peripheral: CBPeripheralManager, didReceiveReadRequest: CBATTRequest) {
        handlingScope.launch {
            val identifier = CBCharacteristicIdentity(didReceiveReadRequest.characteristic)
            logger.info(TAG) { "Device ${didReceiveReadRequest.central.identifier} attempting to read $identifier at ${didReceiveReadRequest.offset}" }
            val response = readActions[identifier]?.invoke(
                DefaultConnectedDevice(
                    didReceiveReadRequest.central,
                ),
                didReceiveReadRequest.offset.toInt(),
            ) ?: GattResponse.InvalidHandle
            if (response is GattResponse.ReadSuccess) {
                if (didReceiveReadRequest.offset.toInt() == 0 && response.value.size > MAX_ATTRIBUTE_LENGTH) {
                    logger.debug(TAG) { "Read of $identifier answered with ${response.value.size} bytes, longer than the $MAX_ATTRIBUTE_LENGTH bytes an attribute holds" }
                }
                didReceiveReadRequest.setValue(response.value.toNSData())
            }

            if (peripheral.state == CBPeripheralManagerStatePoweredOn) {
                peripheral.respondToRequest(didReceiveReadRequest, response.statusCode.toLong())
            }
        }
    }

    override fun peripheralManager(peripheral: CBPeripheralManager, didReceiveWriteRequests: List<*>) {
        handlingScope.launch {
            val requests = didReceiveWriteRequests.typedList<CBATTRequest>()
            val responses = requests.map { writeRequest ->
                val identifier = CBCharacteristicIdentity(writeRequest.characteristic)
                val value = writeRequest.value?.asBytes ?: byteArrayOf()
                logger.info(TAG) { "Device ${writeRequest.central.identifier} wrote $value for $identifier at offset ${writeRequest.offset}" }
                writeActions[identifier]?.invoke(
                    DefaultConnectedDevice(
                        writeRequest.central,
                    ),
                    value,
                    writeRequest.offset.toInt(),
                ) ?: GattResponse.InvalidHandle
            }
            val response = responses.firstOrNull { it is GattResponse.Error } ?: GattResponse.WriteSuccess.Acknowledged
            if (peripheral.state == CBPeripheralManagerStatePoweredOn) {
                peripheral.respondToRequest(requests.first(), response.statusCode.toLong())
            }
        }
    }

    override fun peripheralManagerDidStartAdvertising(peripheral: CBPeripheralManager, error: NSError?) {
        didStartAdvertising.complete(error == null)
    }

    override fun peripheralManagerIsReadyToUpdateSubscribers(peripheral: CBPeripheralManager) {
        handleReadyToUpdateSubscribers()
    }

    internal fun handleReadyToUpdateSubscribers() {
        available.complete()
    }
}
