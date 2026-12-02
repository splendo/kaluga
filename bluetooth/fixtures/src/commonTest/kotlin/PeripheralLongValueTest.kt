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

package com.splendo.kaluga.bluetooth.fixtures

import kotlin.test.Test

class PeripheralLongValueTest {
    @Test fun longReadAtTheDefaultMtu() = runScenario(PeripheralLongValueScenarios.longReadAtTheDefaultMtu)

    @Test fun longReadAtALargeMtu() = runScenario(PeripheralLongValueScenarios.longReadAtALargeMtu)

    @Test fun readOfTheMaximumAttributeLengthAtTheDefaultMtu() = runScenario(PeripheralLongValueScenarios.readOfTheMaximumAttributeLengthAtTheDefaultMtu)

    @Test fun readOfTheMaximumAttributeLengthAtALargeMtu() = runScenario(PeripheralLongValueScenarios.readOfTheMaximumAttributeLengthAtALargeMtu)

    @Test fun readLongerThanTheMaximumAttributeLengthAtTheDefaultMtu() = runScenario(PeripheralLongValueScenarios.readLongerThanTheMaximumAttributeLengthAtTheDefaultMtu)

    @Test fun readLongerThanTheMaximumAttributeLengthAtALargeMtu() = runScenario(PeripheralLongValueScenarios.readLongerThanTheMaximumAttributeLengthAtALargeMtu)

    @Test fun longWriteAtTheDefaultMtu() = runScenario(PeripheralLongValueScenarios.longWriteAtTheDefaultMtu)

    @Test fun longWriteAtALargeMtu() = runScenario(PeripheralLongValueScenarios.longWriteAtALargeMtu)

    @Test fun writeOfTheMaximumAttributeLengthAtTheDefaultMtu() = runScenario(PeripheralLongValueScenarios.writeOfTheMaximumAttributeLengthAtTheDefaultMtu)

    @Test fun writeOfTheMaximumAttributeLengthAtALargeMtu() = runScenario(PeripheralLongValueScenarios.writeOfTheMaximumAttributeLengthAtALargeMtu)

    @Test fun writeLongerThanTheMaximumAttributeLengthAtTheDefaultMtu() = runScenario(PeripheralLongValueScenarios.writeLongerThanTheMaximumAttributeLengthAtTheDefaultMtu)

    @Test fun writeLongerThanTheMaximumAttributeLengthAtALargeMtu() = runScenario(PeripheralLongValueScenarios.writeLongerThanTheMaximumAttributeLengthAtALargeMtu)

    @Test fun notificationOfTheFullPayloadAtTheDefaultMtu() = runScenario(PeripheralLongValueScenarios.notificationOfTheFullPayloadAtTheDefaultMtu)

    @Test fun notificationOfTheFullPayloadAtALargeMtu() = runScenario(PeripheralLongValueScenarios.notificationOfTheFullPayloadAtALargeMtu)

    @Test fun writesWithoutResponseInQuickSuccessionAtTheDefaultMtu() = runScenario(PeripheralLongValueScenarios.writesWithoutResponseInQuickSuccessionAtTheDefaultMtu)

    @Test fun writesWithoutResponseInQuickSuccessionAtALargeMtu() = runScenario(PeripheralLongValueScenarios.writesWithoutResponseInQuickSuccessionAtALargeMtu)
}
