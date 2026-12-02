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

class CentralNotificationTest {
    @Test fun notifiesASubscribedCentral() = runScenario(CentralNotificationScenarios.notifiesASubscribedCentral)

    @Test fun disconnectEndsTheSubscription() = runScenario(CentralNotificationScenarios.disconnectEndsTheSubscription)

    @Test fun repeatedEnableSubscribesOnce() = runScenario(CentralNotificationScenarios.repeatedEnableSubscribesOnce)

    @Test fun notifyConfigurationReceivesNotifications() = runScenario(CentralNotificationScenarios.notifyConfigurationReceivesNotifications)

    @Test fun indicateConfigurationReceivesIndications() = runScenario(CentralNotificationScenarios.indicateConfigurationReceivesIndications)

    @Test fun switchingToIndicationsKeepsOneSubscription() = runScenario(CentralNotificationScenarios.switchingToIndicationsKeepsOneSubscription)

    @Test fun notifyOnlyCharacteristicRefusesIndications() = runScenario(CentralNotificationScenarios.notifyOnlyCharacteristicRefusesIndications)

    @Test fun indicateOnlyCharacteristicRefusesNotifications() = runScenario(CentralNotificationScenarios.indicateOnlyCharacteristicRefusesNotifications)

    @Test fun indicationReturnsOnceConfirmed() = runScenario(CentralNotificationScenarios.indicationReturnsOnceConfirmed)

    @Test fun notificationDoesNotWaitForAConfirmation() = runScenario(CentralNotificationScenarios.notificationDoesNotWaitForAConfirmation)

    @Test fun secondIndicationWaitsForTheFirstConfirmation() = runScenario(CentralNotificationScenarios.secondIndicationWaitsForTheFirstConfirmation)

    @Test fun linkDropWithAnUnconfirmedIndication() = runScenario(CentralNotificationScenarios.linkDropWithAnUnconfirmedIndication)

    @Test fun unconfirmedIndication() = runScenario(CentralNotificationScenarios.unconfirmedIndication)
}
