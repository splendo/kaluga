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

class PeripheralDisconnectTest {
    @Test fun readsWritesAndNotifies() = runScenario(PeripheralDisconnectScenarios.readsWritesAndNotifies)

    @Test fun linkDropWithAReadInFlightAnswersEveryPendingAction() = runScenario(PeripheralDisconnectScenarios.linkDropWithAReadInFlightAnswersEveryPendingAction)

    @Test fun requestedDisconnectWithAHeldReadAnswersEveryPendingAction() = runScenario(PeripheralDisconnectScenarios.requestedDisconnectWithAHeldReadAnswersEveryPendingAction)

    @Test fun requestedDisconnectWithAReadAnsweredBeforeTheLinkCloses() = runScenario(PeripheralDisconnectScenarios.requestedDisconnectWithAReadAnsweredBeforeTheLinkCloses)

    @Test fun reconnectAfterADropGivesNewObjects() = runScenario(PeripheralDisconnectScenarios.reconnectAfterADropGivesNewObjects)

    @Test fun linkDropWithAnEnableInFlightFailsTheSubscription() = runScenario(PeripheralDisconnectScenarios.linkDropWithAnEnableInFlightFailsTheSubscription)

    @Test fun twoRequestsForTheSameMtuBothComplete() = runScenario(PeripheralDisconnectScenarios.twoRequestsForTheSameMtuBothComplete)
}
