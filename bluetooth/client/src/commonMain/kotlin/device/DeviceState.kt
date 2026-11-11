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

import com.splendo.kaluga.base.state.HandleAfterOldStateIsRemoved
import com.splendo.kaluga.base.state.KalugaState
import com.splendo.kaluga.bluetooth.BluetoothNames
import com.splendo.kaluga.bluetooth.GattResponse
import com.splendo.kaluga.bluetooth.MTU
import com.splendo.kaluga.bluetooth.RemoteCharacteristic
import com.splendo.kaluga.bluetooth.RemoteDescriptor
import com.splendo.kaluga.bluetooth.RemoteService
import com.splendo.kaluga.bluetooth.Service
import com.splendo.kaluga.bluetooth.WriteType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred

/**
 * An action a [ConnectableDevice] can execute on one of its [com.splendo.kaluga.bluetooth.RemoteAttribute]
 * @property Response the type of [GattResponse] the action will receive.
 */
sealed class DeviceAction<Response : GattResponse> {

    private val _response = CompletableDeferred<Response>()
    internal fun complete(succeeded: Response) {
        _response.complete(succeeded)
    }

    /**
     * Completes [response] with the failure for a remote device that cannot be reached, unless it is already completed.
     */
    internal abstract fun completeUnavailable()

    /**
     * A Deferred that will be completed with [Response] when [DeviceAction] has been handled by the [ConnectableDevice].
     * It completes with [GattResponse.DeviceUnavailable] (or [GattResponse.MTUDeviceUnavailable]) when the device disconnects
     * before the action was handled, and never fails exceptionally.
     * */
    val response: Deferred<Response> by ::_response

    /**
     * Describes this action for logging, naming the attribute it acts on by [names].
     */
    internal open fun describe(names: BluetoothNames): String = toString()

    /**
     * A [DeviceAction] that attempts to read an [com.splendo.kaluga.bluetooth.RemoteAttribute]
     * Returns a [GattResponse.ReadResponse]
     */
    sealed class Read : DeviceAction<GattResponse.ReadResponse>() {

        override fun completeUnavailable() = complete(GattResponse.DeviceUnavailable())

        /**
         * A [DeviceAction.Read] on a [RemoteCharacteristic]
         * @property characteristic the [RemoteCharacteristic] to read the value of
         */
        class Characteristic(val characteristic: RemoteCharacteristic) : Read() {
            override fun toString(): String = describe(BluetoothNames.None)
            override fun describe(names: BluetoothNames): String = "DeviceAction.Read.Characteristic(${names.describe(characteristic)})"
        }

        /**
         * A [DeviceAction.Read] on a [RemoteDescriptor]
         * @property descriptor the [RemoteDescriptor] to read the value of
         */
        class Descriptor(val descriptor: RemoteDescriptor) : Read() {
            override fun toString(): String = describe(BluetoothNames.None)
            override fun describe(names: BluetoothNames): String = "DeviceAction.Read.Descriptor(${names.describe(descriptor)})"
        }
    }

    /**
     * A [DeviceAction] that attempts to write a value to an [com.splendo.kaluga.bluetooth.RemoteAttribute].
     * Returns a [GattResponse.WriteResponse]
     * @property newValue the [ByteArray] to write
     */
    sealed class Write(val newValue: ByteArray) : DeviceAction<GattResponse.WriteResponse>() {

        override fun completeUnavailable() = complete(GattResponse.DeviceUnavailable())

        /**
         * A [DeviceAction.Write] on a [RemoteCharacteristic]
         * @param newValue the [ByteArray] to write
         * @property characteristic the [RemoteCharacteristic] to read the value of
         * @property writeType the [WriteType] to use, or `null` to infer it from the characteristic's properties
         */
        class Characteristic(newValue: ByteArray, val characteristic: RemoteCharacteristic, val writeType: WriteType? = null) : Write(newValue) {
            override fun toString(): String = describe(BluetoothNames.None)
            override fun describe(names: BluetoothNames): String = "DeviceAction.Write.Characteristic(${names.describe(characteristic)})"
        }

        /**
         * A [DeviceAction.Write] on a [RemoteDescriptor]
         * @param newValue the [ByteArray] to write
         * @property descriptor the [RemoteDescriptor] to read the value of
         */
        class Descriptor(newValue: ByteArray, val descriptor: RemoteDescriptor) : Write(newValue) {
            override fun toString(): String = describe(BluetoothNames.None)
            override fun describe(names: BluetoothNames): String = "DeviceAction.Write.Descriptor(${names.describe(descriptor)})"
        }
    }

    /**
     * A [DeviceAction] that updates that notifying status of a [RemoteCharacteristic]
     * Returns a [GattResponse.WriteResponse]
     * @property characteristic the [RemoteCharacteristic] to notify
     */
    sealed class Notification(val characteristic: RemoteCharacteristic) : DeviceAction<GattResponse.WriteResponse>() {

        override fun completeUnavailable() = complete(GattResponse.DeviceUnavailable())

        /**
         * A [Notification] that starts notifying
         * @param characteristic the [RemoteCharacteristic] to notify
         */
        class Enable(characteristic: RemoteCharacteristic) : Notification(characteristic) {
            override fun toString(): String = describe(BluetoothNames.None)
            override fun describe(names: BluetoothNames): String = "DeviceAction.Notification.Enable(${names.describe(characteristic)})"
        }

        /**
         * A [Notification] that stops notifying
         * @param characteristic the [RemoteCharacteristic] to no longer notify
         */
        class Disable(characteristic: RemoteCharacteristic) : Notification(characteristic) {
            override fun toString(): String = describe(BluetoothNames.None)
            override fun describe(names: BluetoothNames): String = "DeviceAction.Notification.Disable(${names.describe(characteristic)})"
        }
    }

    /**
     * A [DeviceAction] that requests an update to the [MTU] size of the device.
     * This is unsupported on iOS
     * Returns a [GattResponse.MTUResponse]
     * @property mtu the [MTU] to request.
     */
    data class RequestMtu(val mtu: MTU) : DeviceAction<GattResponse.MTUResponse>() {

        override fun completeUnavailable() = complete(GattResponse.MTUDeviceUnavailable(mtu))
    }
}

internal const val MAX_ATTRIBUTE_LENGTH = 512

/**
 * The state of a [Device]
 */
sealed interface DeviceState

/**
 * A [DeviceState] indicating the [ConnectableDevice] cannot be connected to
 */
interface NotConnectableDeviceState : DeviceState

/**
 * A [DeviceState] for a [ConnectableDevice] that can be connected to
 */
sealed interface ConnectableDeviceState :
    DeviceState,
    KalugaState {

    /**
     * A [ConnectableDeviceState] where the [ConnectableDevice] is connected
     */
    sealed interface Connected : ConnectableDeviceState {

        /**
         * A [Connected] State where no [RemoteService] has been discovered yet
         */
        interface NoServices : Connected {

            /**
             * Attempts to start discovering the list of [RemoteService] of the [ConnectableDevice]
             */
            fun startDiscovering()

            /**
             * Transitions into a [Discovering] State
             */
            val discoverServices: suspend () -> Discovering
        }

        /**
         * A [Connected] State where the device is discovering the list of [RemoteService]
         */
        interface Discovering : Connected {

            /**
             * Discovers a list of [RemoteService] to transition into [Idle]
             * @param services the list of [RemoteService] discovered
             * @return a transition into an [Idle] State
             */
            fun didDiscoverServices(services: List<RemoteService>): suspend () -> Idle
        }

        /**
         * A [Connected] State indicating all [Service] have been discovered
         */
        sealed interface DiscoveredServices : Connected {
            /**
             * The list of [RemoteService] hat where discovered
             */
            val services: List<RemoteService>
        }

        /**
         * A [Connected] state that holds a current MTU value and allows requesting a new MTU
         */
        sealed interface MtuHolder : Connected {

            /**
             * Requests an update to the [MTU] size of the device
             * @param mtu the new [MTU] size to request
             */
            suspend fun requestMtu(mtu: MTU): DeviceAction.RequestMtu

            /**
             * The current [MTU] size of the device
             */
            val mtu: MTU?
        }

        /**
         * A [DiscoveredServices] State where no [DeviceAction] is currently being executed
         */
        interface Idle :
            DiscoveredServices,
            MtuHolder {

            /**
             * Starts handling a [DeviceAction]
             * @param action the [DeviceAction] to execute
             * @return a transition into a [HandlingAction] state
             */
            fun handleAction(action: DeviceAction<*>): suspend () -> HandlingAction
        }

        /**
         * A [DiscoveredServices] State where a [DeviceAction] is being executed
         */
        interface HandlingAction :
            DiscoveredServices,
            MtuHolder {

            /**
             * The [DeviceAction] currently being executed
             */
            val action: DeviceAction<*>

            /**
             * The list of [DeviceAction] to be executed when [action] has been handled
             */
            val nextActions: List<DeviceAction<*>>

            /**
             * Adds an additional [DeviceAction] to the [nextActions]
             * @param newAction the [DeviceAction] to add to the queue
             * @return a transition into [HandlingAction] with [newAction] added to [nextActions]
             */
            fun addAction(newAction: DeviceAction<*>): suspend () -> HandlingAction

            /**
             * Transitions into [DiscoveredServices] when [action] has completed
             */
            fun actionCompleted(response: GattResponse): suspend () -> DiscoveredServices
        }

        /**
         * The [ConnectionSettings.ReconnectionSettings] to use for reconnecting when the device disconnects unexpectedly
         */
        val reconnectionSettings: ConnectionSettings.ReconnectionSettings

        /**
         * Starts transitioning to a [Disconnected] State
         */
        fun startDisconnected()

        /**
         * Transitions into a [Connecting] State
         */
        val reconnect: suspend () -> Connecting

        /**
         * Reads the RSSI
         */
        suspend fun readRssi()

        /**
         * Attempts to pair this device
         * @return the [PairingResult] of the request
         */
        suspend fun pair(): PairingResult

        /**
         * Transitions into a [Connected] state where the the [Connected.reconnectionSettings] have been updated to [reconnectionSettings]
         * @param reconnectionSettings the [ConnectionSettings.ReconnectionSettings] to update to
         * @return a transition into a [Connected] state with the new [ConnectionSettings.ReconnectionSettings]
         */
        fun updateReconnectionSettings(reconnectionSettings: ConnectionSettings.ReconnectionSettings): suspend () -> Connected
    }

    /**
     * A [ConnectableDeviceState] where the [Device] is connecting
     */
    interface Connecting : ConnectableDeviceState {

        /**
         * Transitions into a [Disconnecting] State
         */
        val cancelConnection: suspend () -> Disconnecting

        /**
         * Transitions into a [Connected.NoServices] State
         */
        val didConnect: suspend () -> Connected.NoServices

        /**
         * Starts cancelling the connection
         */
        fun handleCancel()
    }

    /**
     * A [ConnectableDeviceState] where the [Device] is disconnected
     */
    interface Disconnected : ConnectableDeviceState {

        /**
         * Transitions into a [Connecting] State
         * @param reconnectionSettings the [ConnectionSettings.ReconnectionSettings] to use for reconnecting when the device disconnects unexpectedly
         * @return a transition to a [Connecting] state
         */
        fun connect(reconnectionSettings: ConnectionSettings.ReconnectionSettings): suspend () -> Connecting

        /**
         * Starts connecting the device
         * @param reconnectionSettings the [ConnectionSettings.ReconnectionSettings] to use for reconnecting when the device disconnects unexpectedly. If `null` the default will be used
         */
        fun startConnecting(reconnectionSettings: ConnectionSettings.ReconnectionSettings?)
    }

    /**
     * A [ConnectableDeviceState] where the [Device] is disconnecting
     */
    interface Disconnecting : ConnectableDeviceState

    /**
     * Transitions into a [Disconnected] State
     */
    val didDisconnect: suspend () -> Disconnected

    /**
     * Transitions into a [Disconnecting] State
     */
    val disconnecting: suspend () -> Disconnecting

    /**
     * Attempts to unpair the Device
     * @return the [PairingResult] of the request
     */
    suspend fun unpair(): PairingResult
}

internal data object NotConnectableDeviceStateImpl : NotConnectableDeviceState

internal sealed class ConnectableDeviceStateImpl {

    protected abstract val deviceConnectionManager: DeviceConnectionManager

    sealed class Connected : ConnectableDeviceStateImpl() {

        data class NoServices(override val reconnectionSettings: ConnectionSettings.ReconnectionSettings, override val deviceConnectionManager: DeviceConnectionManager) :
            Connected(),
            ConnectableDeviceState.Connected.NoServices {

            override fun startDiscovering() {
                deviceConnectionManager.startDiscovering()
            }

            override val discoverServices = suspend {
                Discovering(reconnectionSettings, deviceConnectionManager)
            }

            override fun updateReconnectionSettings(reconnectionSettings: ConnectionSettings.ReconnectionSettings) = suspend {
                copy(reconnectionSettings = reconnectionSettings)
            }
        }

        data class Discovering(override val reconnectionSettings: ConnectionSettings.ReconnectionSettings, override val deviceConnectionManager: DeviceConnectionManager) :
            Connected(),
            ConnectableDeviceState.Connected.Discovering,
            HandleAfterOldStateIsRemoved<ConnectableDeviceState> {

            override fun didDiscoverServices(services: List<RemoteService>): suspend () -> Idle = { Idle(reconnectionSettings, null, services, deviceConnectionManager) }

            override fun updateReconnectionSettings(reconnectionSettings: ConnectionSettings.ReconnectionSettings) = suspend {
                copy(reconnectionSettings = reconnectionSettings)
            }

            override suspend fun afterOldStateIsRemoved(oldState: ConnectableDeviceState) {
                deviceConnectionManager.discoverServices()
            }
        }

        data class Idle(
            override val reconnectionSettings: ConnectionSettings.ReconnectionSettings,
            override val mtu: MTU?,
            override val services: List<RemoteService>,
            override val deviceConnectionManager: DeviceConnectionManager,
        ) : Connected(),
            ConnectableDeviceState.Connected.Idle {
            override fun handleAction(action: DeviceAction<*>) = suspend { HandlingAction(action, emptyList(), reconnectionSettings, mtu, services, deviceConnectionManager) }
            override fun updateReconnectionSettings(reconnectionSettings: ConnectionSettings.ReconnectionSettings) = suspend {
                copy(reconnectionSettings = reconnectionSettings)
            }
            override suspend fun requestMtu(mtu: MTU) = deviceConnectionManager.requestMtu(mtu)
        }

        data class HandlingAction(
            override val action: DeviceAction<*>,
            override val nextActions: List<DeviceAction<*>>,
            override val reconnectionSettings: ConnectionSettings.ReconnectionSettings,
            override val mtu: MTU?,
            override val services: List<RemoteService>,
            override val deviceConnectionManager: DeviceConnectionManager,
        ) : Connected(),
            ConnectableDeviceState.Connected.HandlingAction,
            HandleAfterOldStateIsRemoved<ConnectableDeviceState> {

            override fun addAction(newAction: DeviceAction<*>) = suspend {
                HandlingAction(action, listOf(*nextActions.toTypedArray(), newAction), reconnectionSettings, mtu, services, deviceConnectionManager)
            }

            override fun updateReconnectionSettings(reconnectionSettings: ConnectionSettings.ReconnectionSettings) = suspend {
                copy(reconnectionSettings = reconnectionSettings)
            }

            override fun actionCompleted(response: GattResponse): suspend () -> ConnectableDeviceState.Connected.DiscoveredServices = suspend {
                val newMtu = if (action is DeviceAction.RequestMtu && response is GattResponse.MTUSuccess) {
                    response.mtu
                } else {
                    mtu
                }
                if (nextActions.isEmpty()) {
                    Idle(reconnectionSettings, newMtu, services, deviceConnectionManager)
                } else {
                    val nextAction = nextActions.first()
                    val remainingActions = nextActions.drop(1)
                    HandlingAction(nextAction, remainingActions, reconnectionSettings, newMtu, services, deviceConnectionManager)
                }
            }

            override suspend fun afterOldStateIsRemoved(oldState: ConnectableDeviceState) {
                if (oldState is HandlingAction && oldState.action === action) return
                deviceConnectionManager.performAction(action)
            }

            override suspend fun requestMtu(mtu: MTU) = deviceConnectionManager.requestMtu(mtu)
        }

        fun startDisconnected() = deviceConnectionManager.startDisconnecting()

        abstract val reconnectionSettings: ConnectionSettings.ReconnectionSettings

        val reconnect = suspend {
            Connecting(reconnectionSettings, deviceConnectionManager)
        }

        suspend fun readRssi() {
            deviceConnectionManager.readRssi()
        }

        suspend fun pair(): PairingResult = deviceConnectionManager.pair()
    }

    data class Connecting(private val reconnectionSettings: ConnectionSettings.ReconnectionSettings, override val deviceConnectionManager: DeviceConnectionManager) :
        ConnectableDeviceStateImpl(),
        ConnectableDeviceState.Connecting,
        HandleAfterOldStateIsRemoved<ConnectableDeviceState> {

        override val cancelConnection = disconnecting

        override fun handleCancel() = deviceConnectionManager.cancelConnecting()

        override val didConnect = suspend {
            Connected.NoServices(reconnectionSettings, deviceConnectionManager)
        }

        override suspend fun afterOldStateIsRemoved(oldState: ConnectableDeviceState) {
            when (oldState) {
                is Disconnected, is Connected -> deviceConnectionManager.connect()

                else -> {
                    // do nothing: TODO check all these are correct, e.g. Disconnecting
                }
            }
        }
    }

    data class Disconnected(override val deviceConnectionManager: DeviceConnectionManager) :
        ConnectableDeviceStateImpl(),
        ConnectableDeviceState.Disconnected {

        override fun startConnecting(reconnectionSettings: ConnectionSettings.ReconnectionSettings?) = deviceConnectionManager.startConnecting(reconnectionSettings)

        override fun connect(reconnectionSettings: ConnectionSettings.ReconnectionSettings): suspend () -> ConnectableDeviceState.Connecting = {
            Connecting(reconnectionSettings, deviceConnectionManager)
        }
    }

    data class Disconnecting(override val deviceConnectionManager: DeviceConnectionManager) :
        ConnectableDeviceStateImpl(),
        ConnectableDeviceState.Disconnecting,
        HandleAfterOldStateIsRemoved<ConnectableDeviceState> {

        override suspend fun afterOldStateIsRemoved(oldState: ConnectableDeviceState) {
            when (oldState) {
                is Connecting, is Connected -> deviceConnectionManager.disconnect()
                else -> {}
            }
        }
    }

    val didDisconnect = suspend {
        Disconnected(deviceConnectionManager)
    }

    val disconnecting = suspend {
        Disconnecting(deviceConnectionManager)
    }

    suspend fun unpair(): PairingResult = deviceConnectionManager.unpair()
}
