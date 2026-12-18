package app.lawnchair.n6iii

import dev.hificontrol.n6launcher.UiText
import dev.hificontrol.n6launcher.R

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import app.lawnchair.LawnchairLauncher
import com.android.launcher3.LauncherState
import dev.hificontrol.n6launcher.MainActivity
import dev.hificontrol.n6launcher.PlayerService
import dev.hificontrol.n6launcher.TransportButton

/** First Hi-Fi home surface. Quickstep's launcher and drag layer stay intact underneath it. */
class HiFiHomeLayer(private val launcher: LawnchairLauncher) : LinearLayout(launcher) {
    private val backgroundColor = Color.rgb(13, 17, 22)
    private val panel = Color.rgb(27, 34, 40)
    private val copper = Color.rgb(215, 173, 121)
    private val primaryTextColor = Color.rgb(244, 240, 233)
    private val secondary = Color.rgb(152, 160, 165)
    private val trackTitle = label(UiText.get(R.string.hifi_music_on_n6iii_ecbc55), 19, primaryTextColor, true)
    private val trackArtist = label(UiText.get(R.string.hifi_choose_a_track_from_the_library_0f1f5e), 14, secondary, false)
    private val trackQuality = label("", 12, copper, true)
    private val playPause = TransportButton(context, TransportButton.PLAY, copper)
    private var serviceBound = false
    private var receiverRegistered = false
    private val playerConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            (binder as? PlayerService.LocalBinder)?.requestState()
        }
        override fun onServiceDisconnected(name: ComponentName) = Unit
    }
    private val playerStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val title = intent.getStringExtra("title").orEmpty()
            val artist = intent.getStringExtra("artist").orEmpty()
            val quality = intent.getStringExtra("quality").orEmpty()
            trackTitle.text = title.ifBlank { UiText.get(R.string.hifi_music_on_n6iii_ecbc55) }
            trackArtist.text = artist.ifBlank { UiText.get(R.string.hifi_choose_a_track_from_the_library_0f1f5e) }
            trackQuality.text = if (intent.getStringExtra("uri").isNullOrEmpty()) "" else quality
            playPause.setSymbol(if (intent.getBooleanExtra("playing", false))
                TransportButton.PAUSE else TransportButton.PLAY)
        }
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(backgroundColor)
        setPadding(dp(20), dp(44), dp(20), dp(28))

        addView(label("HI-FI CONTROL", 14, copper, true))
        addView(label(UiText.get(R.string.hifi_now_playing_a94943), 25, primaryTextColor, true).apply {
            setPadding(0, dp(36), 0, dp(16))
        })

        val playerCard = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(22))
            background = rounded(panel)
            addView(trackTitle.apply {
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
            })
            addView(trackArtist.apply {
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(8), 0, 0)
            })
            addView(trackQuality.apply { setPadding(0, dp(8), 0, 0) })
            val controls = LinearLayout(context).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, 0)
                addView(control(TransportButton(context, TransportButton.PREVIOUS, copper), PlayerService.PREVIOUS))
                addView(control(playPause, PlayerService.TOGGLE))
                addView(control(TransportButton(context, TransportButton.NEXT, copper), PlayerService.NEXT))
            }
            addView(controls)
            setOnClickListener { openCurrentPlayer() }
        }
        addView(playerCard, LayoutParams(LayoutParams.MATCH_PARENT, dp(190)))

        addView(View(context), LayoutParams(1, 0, 1f))
        addView(label(UiText.get(R.string.hifi_device_dba20a), 20, primaryTextColor, true).apply {
            setPadding(0, 0, 0, dp(14))
        })
        action(UiText.get(R.string.hifi_music_26d99d), UiText.get(R.string.hifi_player_and_library_8756b5)) { openCurrentPlayer() }
        action(UiText.get(R.string.hifi_apps_39c4b4), UiText.get(R.string.hifi_all_apps_on_the_player_1db9f0)) {
            launcher.startActivity(Intent(launcher, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_START_PAGE, MainActivity.START_APPS))
        }
    }

    private fun openCurrentPlayer() {
        launcher.startActivity(Intent(launcher, MainActivity::class.java))
    }

    private fun control(view: TransportButton, action: String) = view.apply {
        layoutParams = LayoutParams(dp(60), dp(50))
        setOnClickListener {
            launcher.startService(Intent(launcher, PlayerService::class.java).setAction(action))
        }
    }

    fun startObserving() {
        if (receiverRegistered) return
        launcher.registerReceiver(playerStateReceiver, IntentFilter(PlayerService.STATE))
        receiverRegistered = true
        serviceBound = launcher.bindService(
            Intent(launcher, PlayerService::class.java), playerConnection, Context.BIND_AUTO_CREATE
        )
    }

    fun stopObserving() {
        if (serviceBound) launcher.unbindService(playerConnection)
        serviceBound = false
        if (receiverRegistered) launcher.unregisterReceiver(playerStateReceiver)
        receiverRegistered = false
    }

    override fun onDetachedFromWindow() {
        stopObserving()
        super.onDetachedFromWindow()
    }

    private fun action(title: String, subtitle: String, onClick: () -> Unit): View {
        val row = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = rounded(panel)
            addView(label(title, 17, primaryTextColor, true))
            addView(label(subtitle, 12, secondary, false).apply {
                setPadding(0, dp(4), 0, 0)
            })
            setOnClickListener { onClick() }
        }
        val params = LayoutParams(LayoutParams.MATCH_PARENT, dp(78))
        params.bottomMargin = dp(10)
        addView(row, params)
        return row
    }

    private fun label(text: String, size: Int, color: Int, bold: Boolean) = TextView(context).apply {
        this.text = text
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun rounded(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(14).toFloat()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
}
