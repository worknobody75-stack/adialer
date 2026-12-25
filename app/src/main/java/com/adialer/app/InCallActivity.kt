package com.adialer.app

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.telecom.Call
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView

/** Call screen: shows the current call with answer / decline / mute / speaker / hold / keypad. */
@Suppress("DEPRECATION")
class InCallActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private val listener: () -> Unit = { render() }
    private val ticker = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 1000)
        }
    }

    private lateinit var avatarView: TextView
    private lateinit var nameView: TextView
    private lateinit var statusView: TextView
    private lateinit var controls: LinearLayout
    private lateinit var actions: LinearLayout
    private lateinit var keypad: GridLayout
    private lateinit var dtmfView: TextView
    private var shownNumber: String? = null
    private var shownName: String = ""
    private var keypadVisible = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        setContentView(buildUi())
    }

    override fun onStart() {
        super.onStart()
        CallHolder.addListener(listener)
        handler.post(ticker)
    }

    override fun onStop() {
        CallHolder.removeListener(listener)
        handler.removeCallbacks(ticker)
        super.onStop()
    }

    // ---- UI ----

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(24), dp(72), dp(24), dp(48))
        }
        avatarView = TextView(this).apply {
            textSize = 40f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#5F6368")) }
            layoutParams = LinearLayout.LayoutParams(dp(112), dp(112)).apply { bottomMargin = dp(20) }
        }
        root.addView(avatarView)
        nameView = text(28f, Color.WHITE)
        statusView = text(16f, Color.parseColor("#B0BEC5"))
        dtmfView = text(22f, Color.WHITE)
        root.addView(nameView)
        root.addView(statusView)
        root.addView(dtmfView)
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        keypad = GridLayout(this).apply { columnCount = 3; visibility = View.GONE }
        for (d in "123456789*0#") {
            keypad.addView(circleButton(d.toString(), Color.parseColor("#2A2A2A")) {
                CallHolder.sendDtmf(d)
                dtmfView.text = dtmfView.text.toString() + d
            })
        }
        root.addView(keypad)

        controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        root.addView(controls)

        actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(32), 0, 0)
        }
        root.addView(actions)
        return root
    }

    private fun text(sizeSp: Float, color: Int) = TextView(this).apply {
        textSize = sizeSp
        setTextColor(color)
        gravity = Gravity.CENTER
        setPadding(0, dp(4), 0, dp(4))
    }

    /** Google-Phone style control: round icon button with a caption underneath. */
    private fun labelledButton(symbol: String, caption: String, bg: Int, size: Int = 64, onClick: () -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(TextView(context).apply {
                text = symbol
                textSize = 24f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(bg) }
                layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
                contentDescription = caption
            })
            addView(TextView(context).apply {
                text = caption
                textSize = 12f
                setTextColor(Color.parseColor("#B0BEC5"))
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, 0)
            })
            isClickable = true
            setOnClickListener { onClick() }
        }

    private fun circleButton(label: String, bg: Int, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 15f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(bg) }
            layoutParams = LinearLayout.LayoutParams(dp(76), dp(76)).apply { setMargins(dp(10), dp(10), dp(10), dp(10)) }
            minimumHeight = dp(48)
            setOnClickListener { onClick() }
        }

    private fun render() {
        val call = CallHolder.primary()
        if (call == null) {
            finish()
            return
        }
        val number = call.details.handle?.schemeSpecificPart.orEmpty()
        if (number != shownNumber) {
            shownNumber = number
            shownName = lookupName(number) ?: number.ifBlank { "Unknown" }
        }
        nameView.text = shownName
        avatarView.text = shownName.firstOrNull { it.isLetter() }?.uppercase() ?: "#"
        statusView.text = statusText(call, number)

        val ringing = call.state == Call.STATE_RINGING
        controls.removeAllViews()
        actions.removeAllViews()
        keypad.visibility = if (keypadVisible && !ringing) View.VISIBLE else View.GONE
        dtmfView.visibility = if (keypadVisible && !ringing) View.VISIBLE else View.GONE

        if (!ringing) {
            val on = Color.parseColor("#1A73E8")
            val off = Color.parseColor("#303134")
            controls.addView(labelledButton("🎤", "Mute", if (CallHolder.isMuted()) on else off) { CallHolder.toggleMute() })
            controls.addView(labelledButton("⠿", "Keypad", if (keypadVisible) on else off) {
                keypadVisible = !keypadVisible
                render()
            })
            controls.addView(labelledButton("🔊", "Speaker", if (CallHolder.isSpeaker()) on else off) { CallHolder.toggleSpeaker() })
            controls.addView(labelledButton("⏸", "Hold", if (call.state == Call.STATE_HOLDING) on else off) { CallHolder.toggleHold() })
            actions.addView(labelledButton("✆", "End", Color.parseColor("#D93025"), 72) { CallHolder.hangUp() })
        } else {
            actions.addView(labelledButton("✆", "Decline", Color.parseColor("#D93025"), 72) { CallHolder.hangUp() })
            actions.addView(labelledButton("✆", "Answer", Color.parseColor("#1E8E3E"), 72) { CallHolder.answer() })
        }
    }

    private fun statusText(call: Call, number: String): String = when (call.state) {
        Call.STATE_RINGING -> if (shownName != number) "Incoming call  $number" else "Incoming call"
        Call.STATE_DIALING, Call.STATE_CONNECTING -> "Calling…"
        Call.STATE_HOLDING -> "On hold"
        Call.STATE_ACTIVE -> {
            val start = call.details.connectTimeMillis
            if (start > 0) formatElapsed((System.currentTimeMillis() - start) / 1000) else "Connected"
        }
        Call.STATE_DISCONNECTING, Call.STATE_DISCONNECTED -> "Call ended"
        else -> ""
    }

    private fun formatElapsed(totalSec: Long): String {
        val s = totalSec.coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
    }

    private fun lookupName(number: String): String? {
        if (number.isBlank()) return null
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        return try {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: Exception) {
            null
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
