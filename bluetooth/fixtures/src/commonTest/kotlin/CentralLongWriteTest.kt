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

class CentralLongWriteTest {
    @Test fun longWriteOfATypedValueAtTheDefaultMtu() = runScenario(CentralLongWriteScenarios.longWriteOfATypedValueAtTheDefaultMtu)

    @Test fun longWriteOfATypedValueAtALargeMtu() = runScenario(CentralLongWriteScenarios.longWriteOfATypedValueAtALargeMtu)

    @Test fun longWriteOfATypedValueWithoutItsTailAtTheDefaultMtu() = runScenario(CentralLongWriteScenarios.longWriteOfATypedValueWithoutItsTailAtTheDefaultMtu)

    @Test fun longWriteOfATypedValueWithoutItsTailAtALargeMtu() = runScenario(CentralLongWriteScenarios.longWriteOfATypedValueWithoutItsTailAtALargeMtu)

    @Test fun valueEndingInsideItsTailIsNotWrittenAtTheDefaultMtu() = runScenario(CentralLongWriteScenarios.valueEndingInsideItsTailIsNotWrittenAtTheDefaultMtu)

    @Test fun valueEndingInsideItsTailIsNotWrittenAtALargeMtu() = runScenario(CentralLongWriteScenarios.valueEndingInsideItsTailIsNotWrittenAtALargeMtu)
}
