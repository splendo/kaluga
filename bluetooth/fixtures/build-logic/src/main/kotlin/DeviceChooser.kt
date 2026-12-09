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

package com.splendo.kaluga.bluetooth.fixtures.scenarios

import java.util.concurrent.ConcurrentHashMap

/**
 * Answers the device chooser `navigator.bluetooth.requestDevice` opens on [page]: picks the first device it lists that
 * [wanted] accepts, by the id and the name the chooser shows. Chrome repeats the prompt as it finds more devices, so a
 * prompt without a wanted device waits for the next.
 */
class DeviceChooser(private val page: DevToolsSession, private val log: (String) -> Unit, private val wanted: (id: String, name: String) -> Boolean) {

    private val answered = ConcurrentHashMap.newKeySet<String>()

    fun enable() {
        page.on("DeviceAccess.deviceRequestPrompted", ::prompted)
        page.call("DeviceAccess.enable")
    }

    private fun prompted(event: Json) {
        val prompt = event["id"].toString()
        val devices = (event["devices"] as? List<*>).orEmpty().map { it as Map<*, *> }.map { it["id"].toString() to it["name"].toString() }
        if (prompt in answered) return
        val device = devices.firstOrNull { (id, name) -> wanted(id, name) }
        if (device == null) {
            log("chooser $prompt lists ${devices.ifEmpty { "nothing" }}, waiting for the wanted device")
            return
        }
        answered += prompt
        log("chooser $prompt: picking ${device.first} '${device.second}' of $devices")
        page.call("DeviceAccess.selectPrompt", mapOf("id" to prompt, "deviceId" to device.first))
    }
}
