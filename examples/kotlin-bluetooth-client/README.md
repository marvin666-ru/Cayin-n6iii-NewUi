# Kotlin client for Cayin N6iii

Copy [CayinClient.kt](CayinClient.kt) into your Android app. It uses Android Bluetooth and JSON APIs and needs no additional library. Pair the phone with the Cayin, enable **Phone control** on the Cayin and pass its bonded `BluetoothDevice` to the client. For a client targeting Android 12 or higher, declare and request `BLUETOOTH_CONNECT` before accessing bonded devices or creating the client. [Android Bluetooth permissions](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions)

Create one client per connection. Connect and read on a background worker. The example below assumes `pairedCayin` is the device selected by the user and `onState` forwards the packet to your UI on the main thread.

```kotlin
val client = CayinClient(pairedCayin)
client.use {
    client.connect()
    while (true) {
        val state = client.readState() ?: break
        onState(state)
    }
}
```

From a separate background worker, call `client.play()`, `client.pause()` or `client.next()` in response to user actions. Enable the controls after a state packet contains a nonempty `player`. Read `title`, `artist`, `playing` and `positionMs` from the state. Track fields may be absent when `ready` is false. Use the next state packet to confirm changes.

Handle connection and I/O errors in the app. Call `client.close()` from another thread if the user disconnects while connect or read is blocked. Create a new client on reconnect.

[Protocol reference](../../docs/en/REMOTE_CONTROL.md) · [Быстрый старт на русском](../../docs/REMOTE_CONTROL.md)
