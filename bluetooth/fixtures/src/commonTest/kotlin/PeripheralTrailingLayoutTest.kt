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

class PeripheralTrailingLayoutTest {
    @Test fun withoutTheTail() = runScenario(PeripheralTrailingLayoutScenarios.withoutTheTail)

    @Test fun withPartOfTheTail() = runScenario(PeripheralTrailingLayoutScenarios.withPartOfTheTail)

    @Test fun withTheWholeTail() = runScenario(PeripheralTrailingLayoutScenarios.withTheWholeTail)

    @Test fun endingInsideATrailingField() = runScenario(PeripheralTrailingLayoutScenarios.endingInsideATrailingField)
}
