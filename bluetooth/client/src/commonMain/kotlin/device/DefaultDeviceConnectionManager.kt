/*
 Copyright (c) 2020. Splendo Consulting B.V. The Netherlands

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

package com.splendo.kaluga.bluetooth.device

import com.splendo.kaluga.base.collections.concurrentMutableMapOf
import com.splendo.kaluga.bytes.toHexString
import com.splendo.kaluga.bluetooth.GattResponse
import com.splendo.kaluga.bluetooth.MTU
import com.splendo.kaluga.bluetooth.RSSI
import com.splendo.kaluga.bluetooth.RemoteCharacteristic
import com.splendo.kaluga.bluetooth.RemoteService
import com.splendo.kaluga.bluetooth.RemoteServiceWrapper
import com.splendo.kaluga.bluetooth.Service
import com.splendo.kaluga.bluetooth.UUID
import com.splendo.kaluga.bluetooth.uuidString
import com.splendo.kaluga.logging.debug
import com.splendo.kaluga.logging.error
import com.splendo.kaluga.logging.info
import com.splendo.kaluga.logging.warn
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.Channel.Factory.UNLIMITED
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlin.jvm.JvmName

/**
 * A manager for connecting a [Device]
 */
interface DeviceConnectionManager {

    /**
     * Builder for creating a [BaseDeviceConnectionManager]
     */
    interface Builder {

        /**
         * Creates a [DeviceConnectionManager]
         * @param deviceWrapper the [DeviceWrapper] wrapping the [ConnectableDevice]
         * @param settings the [ConnectionSettings] to apply for connecting
         * @param coroutineScope the [CoroutineScope] on which the device should be managed
         * @return the created [DeviceConnectionManager]
         */
        fun create(deviceWrapper: DeviceWrapper, settings: ConnectionSettings, coroutineScope: CoroutineScope): DeviceConnectionManager
    }

    /**
     * The state of a [DeviceConnectionManager]
     */
    enum class State {
        /**
         * Device is disconnected
         */
        DISCONNECTED,

        /**
         * Device is disconnecting
         */
        DISCONNECTING,

        /**
         * Device is connected
         */
        CONNECTED,

        /**
         * Device is connecting
         */
        CONNECTING,
    }

    /**
     * Events detected by a [DeviceConnectionManager]
     */
    sealed class Event {

        /**
         * [Event] indicating the device started connecting
         * @param reconnectionSettings the [ConnectionSettings.ReconnectionSettings] to use when reconnecting if the device disconnects unexpectedly
         */
        data class Connecting(val reconnectionSettings: ConnectionSettings.ReconnectionSettings) : Event()

        /**
         * [Event] indicating the device cancelled connecting
         */
        data object CancelledConnecting : Event()

        /**
         * [Event] indicating the device did connect
         */
        data object Connected : Event()

        /**
         * [Event] indicating the device started disconnecting
         */
        data object Disconnecting : Event()

        /**
         * [Event] indicating the device did disconnect
         * @property isIntentional if `true` this disconnect was triggered by an explicit call in the code to disconnect.
         * @property onDisconnect the action to execute once the event has been handled
         */
        data class Disconnected(val isIntentional: Boolean, val onDisconnect: suspend () -> Unit) : Event()

        /**
         * [Event] indicating the device started discovering services
         */
        data object Discovering : Event()

        /**
         * [Event] indicating the device has discovered a list of [RemoteService]
         * @property services the list of [RemoteService] discovered
         */
        data class DiscoveredServices(val services: List<RemoteService>) : Event()

        /**
         * [Event] indicating a [DeviceAction] should be scheduled
         * @property action the [DeviceAction] to schedule
         */
        data class AddAction(val action: DeviceAction<*>) : Event()

        /**
         * [Event] indicating the device completed executing a [DeviceAction]
         * @property action the [DeviceAction] that was executed
         */
        data class CompletedAction<R : GattResponse>(val action: DeviceAction<R>?, val response: R) : Event() {
            fun complete() {
                action?.complete(response)
            }
        }
    }

    /**
     * A [Flow] of all the [Event] detected by the connection manager
     */
    val events: Flow<Event>

    /**
     * A [Flow] of the RSSI value of the device
     */
    val rssi: Flow<RSSI>

    /**
     * Gets the current [State] of the device
     */
    fun getCurrentState(): State

    /**
     * Starts connecting to the device
     */
    fun connect()

    /**
     * Starts discovering [Service] for the device
     */
    suspend fun discoverServices()

    /**
     * Starts disconnecting from the device
     */
    fun disconnect()

    /**
     * Starts reading the latest RSSI value of the device
     */
    suspend fun readRssi()

    /**
     * Starts performing a [DeviceAction]
     * @param action the [DeviceAction] to perform
     */
    suspend fun performAction(action: DeviceAction<*>)

    /**
     * Fires an [Event.Connecting]
     * @param reconnectionSettings the [ConnectionSettings.ReconnectionSettings] to use when reconnecting if the device disconnects unexpectedly. If `null` the default will be used.
     */
    fun startConnecting(reconnectionSettings: ConnectionSettings.ReconnectionSettings? = null)

    /**
     * Fires an [Event.CancelledConnecting]
     */
    fun cancelConnecting()

    /**
     * Fires an [Event.Connected]
     */
    fun handleConnect()

    /**
     * Fires an [Event.Discovering]
     */
    fun startDiscovering()

    /**
     * Fires an [Event.Disconnecting]
     */
    fun startDisconnecting()

    /**
     * Fires an [Event.Disconnected]. Every action pending on the connection completes with [GattResponse.DeviceUnavailable]
     * and the [RemoteService]s discovered on it are invalidated.
     * @param onDisconnect the platform cleanup to run once the device has handled the event
     */
    fun handleDisconnect(onDisconnect: (suspend () -> Unit)? = null)

    /**
     * Fires an [Event.AddAction] with [DeviceAction.RequestMtu]
     */
    fun requestMtu(mtu: MTU): DeviceAction.RequestMtu

    /**
     * Ends the current connection the way [handleDisconnect] does (services invalidated, the pending action answered with
     * [GattResponse.DeviceUnavailable]) and disconnects the device
     */
    suspend fun reset()

    /**
     * Pairs the device
     * @return the [PairingResult] of the request
     */
    suspend fun pair(): PairingResult

    /**
     * Unpairs from the device
     * @return the [PairingResult] of the request
     */
    suspend fun unpair(): PairingResult
}

/**
 * A [DeviceConnectionManager] using a [DeviceWrapper]
 * @param deviceWrapper the [DeviceWrapper] wrapping the [Device]
 * @param settings the [ConnectionSettings] to apply for connecting
 * @param coroutineScope the [CoroutineScope] on which the device should be managed
 */
abstract class BaseDeviceConnectionManager(protected val deviceWrapper: DeviceWrapper, settings: ConnectionSettings, private val coroutineScope: CoroutineScope) :
    DeviceConnectionManager,
    CoroutineScope by coroutineScope {

    internal val logger = settings.logger(deviceWrapper.identifier)

    private val names = settings.names

    private val defaultReconnectionSettings = settings.reconnectionSettings

    protected var currentAction: DeviceAction<*>? = null
    protected val notifyingCharacteristics = concurrentMutableMapOf<String, RemoteCharacteristic>()

    /** The enable [routeNotificationsAhead] routed notifications for, and what notified under that UUID before it. */
    private var routedAhead: Pair<DeviceAction.Notification.Enable, RemoteCharacteristic?>? = null

    // Shared by every RemoteService created on the current connection; see RemoteService.invalidated.
    private var connectionInvalidated = CompletableDeferred<Unit>()

    // That of the connection the current discovery started on. Its services belong to that connection even when they
    // are created after it ended, as the disconnect may be handled on another thread than the discovery.
    private var discoveryInvalidated: CompletableDeferred<Unit>? = null

    private val eventChannel = Channel<DeviceConnectionManager.Event>(UNLIMITED)
    override val events: Flow<DeviceConnectionManager.Event> = eventChannel.receiveAsFlow()

    private val sharedRssi = MutableSharedFlow<RSSI>(0, 1, BufferOverflow.DROP_OLDEST)
    override val rssi = sharedRssi.asSharedFlow()

    private var disconnectingIntentionally: Boolean = false

    override suspend fun readRssi() {
        logger.stateLogger.actionLogger.debug { "Request Read RSSI" }
        requestReadRssi()
    }

    protected abstract suspend fun requestReadRssi()

    protected open fun handleNewRssi(rssi: RSSI) {
        logger.stateLogger.actionLogger.debug { "Updated Rssi $rssi" }
        sharedRssi.tryEmit(rssi)
    }

    protected fun handleNewMtu(response: GattResponse.MTUResponse) {
        logger.stateLogger.actionLogger.debug { "Updated Mtu $response" }
        val action = currentAction
        if (action is DeviceAction.RequestMtu) {
            action.handleActionCompleted(response)
        }
    }

    final override fun startConnecting(reconnectionSettings: ConnectionSettings.ReconnectionSettings?) {
        logger.stateLogger.stateChangeLogger.info { "Start Connecting" }
        disconnectingIntentionally = false
        emitEvent(DeviceConnectionManager.Event.Connecting(reconnectionSettings ?: defaultReconnectionSettings))
    }

    final override fun cancelConnecting() {
        logger.stateLogger.stateChangeLogger.info { "Cancel Connecting" }
        emitEvent(DeviceConnectionManager.Event.CancelledConnecting)
    }

    final override fun handleConnect() {
        logger.stateLogger.stateChangeLogger.info { "Did Connect" }
        discoveryInvalidated = null
        emitEvent(DeviceConnectionManager.Event.Connected)
    }

    final override fun startDisconnecting() {
        logger.stateLogger.stateChangeLogger.info { "Start Disconnecting" }
        emitEvent(DeviceConnectionManager.Event.Disconnecting)
    }

    final override suspend fun performAction(action: DeviceAction<*>) {
        logger.stateLogger.stateChangeLogger.info { "Perform action ${action.describe(names)}" }
        didStartPerformingAction(action)
    }

    protected abstract suspend fun didStartPerformingAction(action: DeviceAction<*>)

    final override suspend fun pair(): PairingResult {
        logger.stateLogger.stateChangeLogger.info { "Pair" }
        return requestStartPairing()
    }

    protected abstract suspend fun requestStartPairing(): PairingResult

    final override suspend fun unpair(): PairingResult {
        logger.stateLogger.stateChangeLogger.info { "Unpair" }
        return requestStartUnpairing()
    }

    protected abstract suspend fun requestStartUnpairing(): PairingResult

    /**
     * Creates a [RemoteService] for a [RemoteServiceWrapper] discovered on the current connection.
     * The service, its characteristics and their descriptors are invalidated by the [handleDisconnect] or [reset] that
     * ends the connection the discovery started on ([startDiscovering]), or the current one outside a discovery: a
     * service whose discovery outlived its connection is created invalidated.
     */
    protected fun createService(wrapper: RemoteServiceWrapper): RemoteService = RemoteService(
        wrapper,
        wrapper.includedServices.map { createService(it) },
        ::emitEvent,
        logger.dataLogger[wrapper.uuid],
        discoveryInvalidated ?: connectionInvalidated,
    )

    final override fun disconnect() {
        disconnectingIntentionally = true
        intentionalDisconnect()
    }

    protected abstract fun intentionalDisconnect()

    /**
     * Fires an [DeviceConnectionManager.Event.Disconnected] after ending the current connection: the services created for
     * it are invalidated and the action being performed completes with [GattResponse.DeviceUnavailable].
     * @param onDisconnect the platform cleanup to run once the device has handled the event
     */
    final override fun handleDisconnect(onDisconnect: (suspend () -> Unit)?) {
        logger.stateLogger.stateChangeLogger.info { "Did Disconnect" }
        val isIntentional = disconnectingIntentionally
        invalidateConnection()
        emitEvent(DeviceConnectionManager.Event.Disconnected(isIntentional) { onDisconnect?.invoke() })
    }

    private fun invalidateConnection() {
        disconnectingIntentionally = false
        // Invalidate the characteristics before the current action: a notification action is answered by its
        // characteristic's queue first, and a completed action does not restart that queue.
        connectionInvalidated.complete(Unit)
        connectionInvalidated = CompletableDeferred()
        currentAction?.completeUnavailable()
        currentAction = null
        routedAhead = null
        notifyingCharacteristics.clear()
    }

    override fun requestMtu(mtu: MTU): DeviceAction.RequestMtu {
        val action = DeviceAction.RequestMtu(mtu)
        emitEvent(DeviceConnectionManager.Event.AddAction(action))
        return action
    }

    final override fun startDiscovering() {
        logger.stateLogger.stateChangeLogger.info { "Start Discovering Services" }
        discoveryInvalidated = connectionInvalidated
        emitEvent(DeviceConnectionManager.Event.Discovering)
    }

    @JvmName("handleDiscoverWrappersCompleted")
    internal fun handleDiscoverCompleted(serviceWrappers: List<RemoteServiceWrapper>) = handleDiscoverCompleted(serviceWrappers.map { createService(it) })

    protected fun handleDiscoverCompleted(services: List<RemoteService>) {
        logger.stateLogger.stateChangeLogger.info { "Discovered services: ${services.map { names.describe(it) }}" }
        emitEvent(DeviceConnectionManager.Event.DiscoveredServices(services))
    }

    /**
     * Completes this action with [response]. A completion for an action whose response is already set (a disconnect
     * answered it) is ignored, so a late platform callback never touches the action of a later connection.
     */
    protected fun <R : GattResponse> DeviceAction<R>.handleActionCompleted(response: R) {
        if (currentAction === this) {
            currentAction = null
        }
        if (isAlreadyCompleted()) return
        handleActionCompleted(response, this)
        logCompletion(response)
        emitEvent(DeviceConnectionManager.Event.CompletedAction(this, response))
    }

    /**
     * Completes this action, the one in flight, with [response] at once, for a transport about to call [handleDisconnect].
     * The disconnect answers the action and, through its characteristic, a notification action as soon as it is reported,
     * ahead of any [DeviceConnectionManager.Event.CompletedAction] still to be handled. Like an action the disconnect
     * answers, it fires no such event, so the actions queued behind it are answered by the disconnect.
     */
    internal fun <R : GattResponse> DeviceAction<R>.completeBeforeDisconnect(response: R) {
        if (currentAction === this) {
            currentAction = null
        }
        if (isAlreadyCompleted()) return
        handleActionCompleted(response, this)
        logCompletion(response)
        complete(response)
    }

    private fun <R : GattResponse> DeviceAction<R>.logCompletion(response: R) {
        when (response) {
            is GattResponse.Success -> logger.stateLogger.actionLogger.info { "Completed ${describe(names)} successfully" }

            is GattResponse.Error -> {
                logger.stateLogger.actionLogger.error { "Failed to complete ${describe(names)}" }
                logUnknownStatus(response, response)
            }

            is GattResponse.DeviceUnavailable -> {
                val cause = response.cause
                if (cause == null) logger.stateLogger.actionLogger.error { "Failed to start ${describe(names)}" } else logLinkDown(cause, response)
            }

            is GattResponse.Superseded -> logger.stateLogger.actionLogger.error { "Failed to start ${describe(names)}" }

            is GattResponse.MTUDeviceUnavailable -> {
                val cause = response.cause
                if (cause == null) logger.stateLogger.actionLogger.error { "Failed to start ${describe(names)}" } else logLinkDown(cause, response)
            }

            is GattResponse.MTUError -> logger.stateLogger.actionLogger.error { "Failed to complete ${describe(names)}: $response" }
        }
    }

    private fun DeviceAction<*>.logLinkDown(cause: GattResponse.Error, response: GattResponse) {
        logger.stateLogger.actionLogger.error { "Failed to complete ${describe(names)}: the link went down as the platform failed it with $cause" }
        logUnknownStatus(cause, response)
    }

    private fun DeviceAction<*>.logUnknownStatus(error: GattResponse.Error, response: GattResponse) {
        if (error is GattResponse.UnknownError) {
            logger.stateLogger.actionLogger.debug { "${describe(names)} failed with status 0x${error.statusCode.toString(16)}, which no other error describes; answered $response" }
        }
    }

    protected open fun <R : GattResponse> handleActionCompleted(response: R, deviceAction: DeviceAction<R>) {}

    /**
     * Routes the notifications of the characteristic this enables to it before the enable is answered, for a platform
     * that may report a notification sent right after the peripheral acknowledged the enable ahead of that
     * acknowledgement. [handleNotificationStateChanged] keeps the route when the enable succeeds and undoes it when it fails.
     */
    internal fun DeviceAction.Notification.Enable.routeNotificationsAhead() {
        routedAhead = this to notifyingCharacteristics.put(characteristic.uuid.uuidString, characteristic)
    }

    protected fun DeviceAction.Notification.handleNotificationStateChanged(response: GattResponse.WriteResponse) {
        val ahead = routedAhead?.takeIf { it.first === this }
        if (ahead != null) routedAhead = null
        val uuid = characteristic.uuid.uuidString
        // A failed request leaves the device notifying as it did, as it leaves RemoteCharacteristic.isNotifying.
        if (!this.response.isCompleted && response is GattResponse.WriteSuccess) {
            when (this) {
                is DeviceAction.Notification.Enable -> {
                    val previous = if (ahead != null) ahead.second else notifyingCharacteristics.put(uuid, characteristic)
                    if (previous != null && previous !== characteristic) {
                        logger.stateLogger.actionLogger.debug {
                            "Enabled notifications of characteristic $uuid while another characteristic with that UUID notifies; notifications of both now reach this one"
                        }
                    }
                }

                is DeviceAction.Notification.Disable -> notifyingCharacteristics.remove(uuid)
            }
        } else if (ahead != null) {
            ahead.second?.let { notifyingCharacteristics[uuid] = it } ?: notifyingCharacteristics.remove(uuid)
        }
        handleActionCompleted(response)
    }

    private fun DeviceAction<*>.isAlreadyCompleted(): Boolean = response.isCompleted.also { isCompleted ->
        if (isCompleted) {
            logger.stateLogger.actionLogger.info { "Ignoring completion of ${describe(names)}: it was already answered" }
        }
    }

    protected fun handleCharacteristicReadOrNotified(uuid: UUID, response: GattResponse.ReadResponse) {
        val action = currentAction
        val isReadResponse = action is DeviceAction.Read.Characteristic && action.characteristic.uuid.uuidString == uuid.uuidString

        // A read response must not be delivered to notification subscribers, even while the characteristic is notifying.
        if (response is GattResponse.ReadSuccess && !isReadResponse) {
            handleCharacteristicNotified(uuid, response)
        }

        if (isReadResponse) {
            notifyingCharacteristics[uuid.uuidString]?.let { characteristic ->
                logger.dataLogger[characteristic.service.uuid][characteristic.uuid].warn("DeviceConnectionManager") {
                    "Characteristic ${uuid.uuidString} updated while a read was in flight and notifications are enabled; " +
                        "consuming it as the read response. A notification arriving in this window cannot be distinguished from the read response and will not reach subscribers."
                }
            }
            handleCharacteristicRead(uuid, response)
        }
    }

    protected fun handleCharacteristicRead(uuid: UUID, response: GattResponse.ReadResponse) {
        val action = currentAction
        if (action is DeviceAction.Read.Characteristic && action.characteristic.uuid.uuidString == uuid.uuidString) {
            if (response is GattResponse.ReadSuccess && response.value.size >= MAX_ATTRIBUTE_LENGTH) {
                logger.stateLogger.actionLogger.debug {
                    "${action.describe(names)} read ${response.value.size} bytes, at or past the $MAX_ATTRIBUTE_LENGTH bytes an attribute holds; the stack reads no further"
                }
            }
            action.handleActionCompleted(response)
        }
    }

    protected fun handleCharacteristicNotified(uuid: UUID, response: GattResponse.ReadSuccess) {
        notifyingCharacteristics[uuid.uuidString]?.let { characteristic ->
            logger.dataLogger[characteristic.service.uuid][characteristic.uuid].info("DeviceConnectionManager") {
                "Notify characteristic ${uuid.uuidString} updated to ${response.value.toHexString(" ")}"
            }
            characteristic.notify(response.value)
        }
    }

    protected fun handleCharacteristicWritten(uuid: UUID, response: GattResponse.WriteResponse) {
        val action = currentAction
        if (action is DeviceAction.Write.Characteristic && action.characteristic.uuid.uuidString == uuid.uuidString) {
            action.handleActionCompleted(response)
        }
    }

    protected fun handleDescriptorRead(uuid: UUID, response: GattResponse.ReadResponse) {
        val action = currentAction
        if (action is DeviceAction.Read.Descriptor && action.descriptor.uuid.uuidString == uuid.uuidString) {
            action.handleActionCompleted(response)
        }
    }

    protected fun handleDescriptorWritten(uuid: UUID, response: GattResponse.WriteResponse) {
        val action = currentAction
        if (action is DeviceAction.Write.Descriptor && action.descriptor.uuid.uuidString == uuid.uuidString) {
            action.handleActionCompleted(response)
        }
    }

    override suspend fun reset() {
        invalidateConnection()
        disconnect()
    }

    private fun emitEvent(event: DeviceConnectionManager.Event) {
        // Channel has unlimited buffer so this will never fail due to capacity
        eventChannel.trySend(event)
    }
}

internal expect class DefaultDeviceConnectionManager : BaseDeviceConnectionManager {
    override fun connect()
    override fun intentionalDisconnect()
    override fun getCurrentState(): DeviceConnectionManager.State
    override suspend fun discoverServices()
    override suspend fun requestReadRssi()
    override suspend fun didStartPerformingAction(action: DeviceAction<*>)
    override suspend fun requestStartPairing(): PairingResult
    override suspend fun requestStartUnpairing(): PairingResult
}
