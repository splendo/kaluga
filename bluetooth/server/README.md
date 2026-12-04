# Bluetooth Server

| Android | iOS | JVM | JS | WasmJS | macOS | tvOS | watchOS |
|:-:|:-:|:-:|:-:|:-:|:-:|:-:|:-:|
| ✅ | ✅ |  |  |  | ✅ |  |  |

This library provides support for acting as a Bluetooth Server: advertising and exposing GATT attributes for clients to read, write and subscribe to.

## Installing
This library is available on Maven Central. You can import Kaluga Bluetooth Server as follows:

```kotlin
repositories {
    // ...
    mavenCentral()
}
// ...
dependencies {
    // ...
    implementation("com.splendo.kaluga.bluetooth:server:$kalugaVersion")
}
```

## Usage
Create a `BluetoothServer` through the `BluetoothServerBuilder`. In it, specify the advertising and the attributes to support:

```kotlin

val server = builder.createServer(context) {
    advertise {
        localName = "Kaluga Server"
        serviceUUIDs(kalugaUUID)
    }
    service(kalugaUUID) {
        characteristic(characteristicUUID) {
            readable {
                GattResponse.ReadSuccess(byteArrayOf())
            }
            writable { _, data, _ ->
                println("Did write ${data.toHexString()}")
                GattResponse.WriteSuccess
            }
            notifiable {
                onSubscribe {
                    coroutineScope.launch {
                        notify(byteArrayOf())
                    }
                }
            }
            
            // Alternative notification
            flowOf(byteArrayOf()).collectTo(coroutineScope) {
                triggerNotification()
            }
            
            // Ignored on iOS
            descriptor(descriptorUUID) {
                
            }
        }
    }
}

val notifiableCharacteristic = server.services[kalugaUUID].characteristics[characteristicUUID] as LocalCharacteristic.Notifiable
notifiableCharacteristic.notifyAll(byteArrayOf())

server.close() // server must be closed when done
```

For (de)serializing the data exchanged with clients, see the `BytesFormat` documentation in [`core`](../core/).

## Platform differences
A central that disconnects ends its subscriptions on both Android and Apple: `onUnsubscribe` runs for it as if it had unsubscribed, and it leaves `subscribedDevices`. A central is subscribed to a characteristic once: enabling notifications again, or notifications and then indications, does not run `onSubscribe` a second time, and one disable or disconnect ends the subscription. A central chooses between notifications and indications through the Client Characteristic Configuration descriptor, and `notify` sends each central the kind it last configured, on a characteristic that has both: a central that enables indications after notifications is sent indications from then on, and writing 0x0000 ends its subscription. On Android the server keeps that descriptor; on Apple CoreBluetooth keeps it and does the same. A kind the characteristic lacks is refused with ATT error 0xFD (Client Characteristic Configuration Descriptor Improperly Configured) on Android, and with 0xF5, a code of CoreBluetooth's own, on Apple.

`notify` returns once the value is sent. On Android that is once the central confirmed an indication, or once the stack sent a notification; on Apple it is once CoreBluetooth took the value, as CoreBluetooth reports no confirmation to a peripheral. Either way one indication to a central is outstanding at a time, so a second waits for the first to be confirmed. A central that does not confirm an indication gets nothing more over that link: after the 30 second ATT transaction timeout the notification fails on Android, and CoreBluetooth ends the link. Some Android stacks end the link then as well; others keep it, and as a server cannot end a link a central opened, they hold back what follows until the central ends it. Kaluga answers such a `notify` on Android with `false` after the 30 seconds, so that the server's notifications to other centrals go on.

Android sends at most 512 bytes of a value that is read, however long the value the server answers with. On Android, Kaluga fails a notification longer than the subscribed central's MTU allows (MTU - 3 bytes) or longer than 512 bytes, and logs a warning.

A read answered with more than 512 bytes, and on Apple a notification longer than the subscribed central takes in one, are logged at debug level on the server's `logger`. The message is only built when the logger takes debug messages.
