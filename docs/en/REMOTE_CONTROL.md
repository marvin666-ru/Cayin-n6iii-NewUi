# Hi-Fi Control Bluetooth protocol

[Русский](../REMOTE_CONTROL.md)

A third-party app can control a Cayin N6iii running Hi-Fi Control over Bluetooth Classic. This document describes protocol version 1 as implemented in Hi-Fi Control 1.0.0-rc.5. The Cayin is the server. It plays the music locally or through its selected output and sends playback information to the client.

[Minimal Kotlin client for Android](../../examples/kotlin-bluetooth-client/README.md).

## Connect

1. Pair the controller with the Cayin in Android Bluetooth settings.
2. On the Cayin, open **Settings → Phone control** and enable **Phone control**. Keep Bluetooth enabled. The server accepts one paired controller at a time. Turn off Phone control when remote access is no longer needed.
3. On Android, select the Cayin from the bonded devices. For a client targeting Android 12 or higher, declare and request `BLUETOOTH_CONNECT`. A client that also discovers nearby devices needs the applicable discovery permissions. [Android Bluetooth permissions](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions)
4. Off the UI thread, call `device.createRfcommSocketToServiceRecord(UUID.fromString("b6917c60-2071-4c5b-998b-18e81abf11a1"))`, then `socket.connect()`. The SDP service name is **Hi-Fi Control**. Close the socket to cancel a blocked read or connection attempt. [Android RFCOMM API](https://developer.android.com/develop/connectivity/bluetooth/connect-bluetooth-devices)

## Wire format

Send and receive one UTF-8 JSON object per line, terminated by LF (`0x0A`). Append LF and flush after writing each command. A socket read can contain part of a line or several lines. Buffer until LF. Keep each request at or below 4,096 bytes before LF. Support at least 512 KiB per received line to accommodate artwork and escaped text. There is no client hello. The server sends `type: "state"` about every 650 ms, with `version: 1`. Library replies can arrive between state packets. After reconnecting, wait for a fresh state and reload any open library or queue page.

## Playback and status

Wait for a state packet before sending a playback command. Use its `player` value as the command target. The built-in player is `dev.hificontrol.n6launcher`. The `players` array lists available sources with `package`, `label` and `title`. Third-party apps appear when the Cayin exposes their active Android media sessions with metadata. Commands depend on the actions advertised by the selected session.

| Command (`cmd`) | Fields |
| --- | --- |
| `selectPlayer` | `package` from `players`. An empty string selects the built-in player. Wait until `state.player` reflects the selection. |
| `play`, `pause`, `next`, `previous` | `player` |
| `seek` | `player`, `positionMs` (integer from 0 to 2,147,483,647, capped by the track duration when known) |
| `setVolume` | `value`, an integer in the Cayin's local Android media-volume range. `state.maxVolume` is the upper bound. The command controls the local music stream. |

For example, send this line followed by LF when the built-in player is selected.

```json
{"cmd":"seek","player":"dev.hificontrol.n6launcher","positionMs":45000}
```

Playback and volume commands have no separate acknowledgement. Use subsequent state packets to update the UI.

| State fields | Meaning |
| --- | --- |
| `player`, `ready`, `waitingForPlayer`, `players` | Selected source, availability of track metadata, pending source and available sources. A selected app may disappear from the list if its media session ends. |
| `volume`, `maxVolume`, `batteryPercent`, `charging` | Local media volume and optional battery status. |
| `trackId`, `title`, `artist`, `album`, `playing`, `durationMs`, `positionMs` | Current track and playback state when `ready` is true. Use `trackId` as a display/cache key. |
| `format`, `bits`, `sampleRate`, `bitrate` | Format, bit depth, sample rate in Hz and bitrate in bits/s. Missing quality values may appear as empty strings or zero. |
| `artwork` | Optional Base64 JPEG, up to 512 px on the longest edge and 192,000 bytes before encoding. Keep it for the same `trackId` when later state packets omit the field. Clear it on track change or when `ready` becomes false. |
| `nativeLibrary`, `queueRevision`, `queueTotal`, `queueIndex`, `playMode`, `favorite` | Built-in library availability and, for the built-in player, queue and current-track status. Queue indices start at zero. |

## Library, queue and playlists

Send these commands only when `nativeLibrary` is true and `player` is the built-in player. Include `player` and a numeric `requestId` with every command. Match replies by `requestId`. Replies contain `type: "libraryResult"`, `version`, `requestId` and `command`. An `error` field contains a localized message. Some successful mutations return just the reply envelope. Use a timeout because requests for an inactive target can be ignored.

```json
{"cmd":"library","player":"dev.hificontrol.n6launcher","requestId":1,"kind":"albums"}
{"cmd":"queuePage","player":"dev.hificontrol.n6launcher","requestId":2,"offset":0}
```

Pages return up to 50 items in `library.items` or `queue.items`, with `offset`, `total` and `revision`. An item has `id`, `kind`, `title`, `subtitle` and `durationMs`, with `playlistId` on playlist rows. Use the item `id` as the zero-based `index` in commands. It is an index in the current list, so keep it with that list's revision. For the next page send `offset + items.length` until it reaches `total`. On a stale-list error, refresh the list before another edit. Use `queue.index` or `state.queueIndex` to highlight the active occurrence, including when a file appears twice.

| Command (`cmd`) | Additional fields and result |
| --- | --- |
| `library` | `kind` is one of `songs`, `albums`, `artists`, `folders`, `playlists`, `favorites`, `hires`, `recent`, `frequent`, `search`. Add `query` for search. Returns the first page. |
| `libraryMore`, `libraryOpen`, `libraryBack` | More takes `revision` and `offset`. Open takes `revision` and `index` and opens a section or plays a song. Back returns the parent page. |
| `libraryPlayAll` | `revision` of the open library view. Starts all songs in that view. |
| `queuePage` | `offset`. Omit it to start near the current track. The response includes `queue.index`. |
| `queuePlay`, `queueRemove`, `queueMove` | Queue `revision` and `index`. Move takes a destination index in `to`. |
| `queueAdd` | Track from the library (`revision` and `index`) or `current: true`. Set `next: true` to play next. The default adds to the end. |
| `playMode` | `value` is 0 for normal, 1 for repeat one, 2 for shuffle and 3 for repeat all. |
| `favorite` | Boolean `value` to add or remove the current track. |
| `lyrics` | Send the current `trackId` and use the echoed ID to match the reply. The server reads the track playing when it handles the request and returns `lyrics` as a string. |
| `playlistChoices` | Returns `playlistChoices` with `id` and `name`. |
| `playlistCreate`, `playlistRename`, `playlistDelete` | Create and rename take `name` (up to 80 characters). Rename and delete take `playlistId`. Create optionally accepts a starting track using the same track fields as `queueAdd`. Set `refresh: true` to return the first page of playlists. |
| `playlistAdd`, `playlistRemove` | Add takes `playlistId` and the same track fields as `queueAdd`. To remove, open a playlist, then send its library `revision` and the track's `index`. |

[Bluetooth server source](../../app/player-ui/src/main/java/dev/hificontrol/n6launcher/RemoteBluetooth.java) · [Library and queue command source](../../app/player-ui/src/main/java/dev/hificontrol/n6launcher/RemoteLibrary.java)
