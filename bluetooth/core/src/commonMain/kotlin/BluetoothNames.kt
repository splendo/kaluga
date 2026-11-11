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

package com.splendo.kaluga.bluetooth

/**
 * Readable names for the [UUID]s of the services, characteristics and descriptors of a device, used to annotate logs.
 * Combine the names of several services with [plus].
 */
interface BluetoothNames {

    /**
     * The name of a service
     * @param service the [UUID] of the service
     * @return the name of the service, or `null` if it has none
     */
    fun serviceName(service: UUID): String?

    /**
     * The name of a characteristic
     * @param service the [UUID] of the service holding the characteristic
     * @param characteristic the [UUID] of the characteristic
     * @return the name of the characteristic, or `null` if it has none
     */
    fun characteristicName(service: UUID, characteristic: UUID): String?

    /**
     * The name of a descriptor
     * @param service the [UUID] of the service holding the characteristic of the descriptor
     * @param characteristic the [UUID] of the characteristic holding the descriptor
     * @param descriptor the [UUID] of the descriptor
     * @return the name of the descriptor, or `null` if it has none
     */
    fun descriptorName(service: UUID, characteristic: UUID, descriptor: UUID): String?

    /**
     * Combines these names with [other]. Where both name the same attribute, these names take precedence.
     * @param other the [BluetoothNames] to add
     * @return the combined [BluetoothNames]
     */
    operator fun plus(other: BluetoothNames): BluetoothNames = CombinedBluetoothNames(listOf(this, other))

    /**
     * [BluetoothNames] that name nothing
     */
    data object None : BluetoothNames {
        override fun serviceName(service: UUID): String? = null
        override fun characteristicName(service: UUID, characteristic: UUID): String? = null
        override fun descriptorName(service: UUID, characteristic: UUID, descriptor: UUID): String? = null
        override fun plus(other: BluetoothNames): BluetoothNames = other
    }
}

/**
 * The [BluetoothNames] of a single service: the name of the service and of its characteristics and their descriptors.
 * @param uuid the [UUID] of the service
 * @param name the name of the service
 * @param characteristics the [Characteristic]s of the service that have a name
 */
open class ServiceNames(val uuid: UUID, val name: String, vararg characteristics: Characteristic) : BluetoothNames {

    /**
     * The name of a characteristic of a [ServiceNames]
     * @property uuid the [UUID] of the characteristic
     * @property name the name of the characteristic
     * @param descriptors the [Descriptor]s of the characteristic that have a name
     */
    class Characteristic(val uuid: UUID, val name: String, vararg descriptors: Descriptor) {

        /**
         * The [Descriptor]s of the characteristic that have a name
         */
        val descriptors: List<Descriptor> = descriptors.toList()

        internal val descriptorsByUuid = this.descriptors.associateBy { it.uuid.key }
    }

    /**
     * The name of a descriptor of a [Characteristic]
     * @property uuid the [UUID] of the descriptor
     * @property name the name of the descriptor
     */
    class Descriptor(val uuid: UUID, val name: String)

    /**
     * The [Characteristic]s of the service that have a name
     */
    val characteristics: List<Characteristic> = characteristics.toList()

    private val serviceKey = uuid.key
    private val characteristicsByUuid = this.characteristics.associateBy { it.uuid.key }

    override fun serviceName(service: UUID): String? = name.takeIf { service.key == serviceKey }

    override fun characteristicName(service: UUID, characteristic: UUID): String? = characteristic(service, characteristic)?.name

    override fun descriptorName(service: UUID, characteristic: UUID, descriptor: UUID): String? =
        characteristic(service, characteristic)?.descriptorsByUuid?.get(descriptor.key)?.name

    private fun characteristic(service: UUID, characteristic: UUID): Characteristic? = characteristicsByUuid[characteristic.key]?.takeIf { service.key == serviceKey }
}

private class CombinedBluetoothNames(private val names: List<BluetoothNames>) : BluetoothNames {
    override fun serviceName(service: UUID): String? = names.firstNotNullOfOrNull { it.serviceName(service) }

    override fun characteristicName(service: UUID, characteristic: UUID): String? = names.firstNotNullOfOrNull { it.characteristicName(service, characteristic) }

    override fun descriptorName(service: UUID, characteristic: UUID, descriptor: UUID): String? =
        names.firstNotNullOfOrNull { it.descriptorName(service, characteristic, descriptor) }

    override fun plus(other: BluetoothNames): BluetoothNames = CombinedBluetoothNames(names + other)
}

// Platform UUIDs differ in case and in how equality is defined, so attributes are matched by their lowercased string.
private val UUID.key: String get() = uuidString.lowercase()
