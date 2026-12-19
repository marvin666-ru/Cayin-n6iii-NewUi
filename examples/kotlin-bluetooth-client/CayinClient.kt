package example.cayin

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.util.UUID

/**
 * A single Bluetooth connection to an already paired Cayin.
 * The caller grants Bluetooth permissions and runs socket operations off the UI thread.
 */
@SuppressLint("MissingPermission")
class CayinClient(device: BluetoothDevice) : Closeable {
    private val socket = device.createRfcommSocketToServiceRecord(
        UUID.fromString("b6917c60-2071-4c5b-998b-18e81abf11a1")
    )
    private val input by lazy { socket.inputStream.bufferedReader(Charsets.UTF_8) }
    private val output by lazy { socket.outputStream.bufferedWriter(Charsets.UTF_8) }

    @Volatile
    private var player = ""

    fun connect() {
        socket.connect()
    }

    /** Call from one reader worker. Returns null when the peer closes the stream. */
    fun readState(): JSONObject? {
        while (true) {
            val line = input.readLine() ?: return null
            val packet = JSONObject(line)
            if (packet.optString("type") != "state") continue
            if (packet.optInt("version") != 1) {
                throw IOException("Unsupported Hi-Fi Control protocol version")
            }
            player = packet.optString("player")
            return packet
        }
    }

    fun play() = send("play")

    fun pause() = send("pause")

    fun next() = send("next")

    @Synchronized
    private fun send(command: String) {
        val target = player
        check(target.isNotEmpty()) { "Wait for a state with an active player" }
        val request = JSONObject().put("cmd", command).put("player", target)
        output.write(request.toString())
        output.write("\n")
        output.flush()
    }

    /** May be called from another thread to interrupt a blocked connect or read. */
    override fun close() {
        socket.close()
    }
}
