package com.example.ffzonetimer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat

class ZoneOverlayService : Service() {
    private lateinit var wm: WindowManager
    private var overlayView: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private var tone: ToneGenerator? = null

    private var hp = 195.0
    private val zoneDmg = 15.0
    private var alokUntilMs = 0L
    private var medDoneMs = 0L
    private var medPending = false
    private var lastTickMs = 0L

    private val tick = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            val dt = ((now - lastTickMs).coerceAtMost(1500L)) / 1000.0
            lastTickMs = now

            val alokActive = now < alokUntilMs
            val netDmg = if (alokActive) (zoneDmg - 3.0).coerceAtLeast(0.0) else zoneDmg
            hp = (hp - netDmg * dt).coerceAtLeast(0.0)

            if (medPending && now >= medDoneMs) {
                hp = (hp + 75.0).coerceAtMost(200.0)
                medPending = false
                tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 180)
            }

            val critHp = if (alokActive) zoneDmg * 4.0 else zoneDmg * 4.0 + 20.0
            val tv = overlayView?.findViewById<TextView>(R.id.tvStatus)
            tv?.text = "HP ${hp.toInt()} | " + when {
                medPending -> "MED ${((medDoneMs - now) / 1000f).coerceAtLeast(0f)}s"
                hp <= critHp -> "PENCET A!"
                alokActive -> "ALOK ${((alokUntilMs - now) / 1000f).coerceAtLeast(0f)}s"
                else -> "AMAN"
            }
            handler.postDelayed(this, 150)
        }
    }

    override fun onCreate() {
        super.onCreate()
        tone = ToneGenerator(AudioManager.STREAM_MUSIC, 80)
        val notif = buildNotif()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                1,
                notif,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(1, notif)
        }

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 220
        }

        val view = LayoutInflater.from(this).inflate(R.layout.overlay_zone, null)
        view.findViewById<Button>(R.id.btnA).setOnClickListener {
            if (!medPending) {
                val now = SystemClock.elapsedRealtime()
                medDoneMs = now + 4000L
                medPending = true
            }
        }
        view.findViewById<Button>(R.id.btnB).setOnClickListener {
            alokUntilMs = SystemClock.elapsedRealtime() + 10000L
        }
        overlayView = view
        wm.addView(view, params)

        lastTickMs = SystemClock.elapsedRealtime()
        handler.post(tick)
    }

    private fun buildNotif(): Notification {
        val chId = "zone_timer"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(chId, "Zone Timer", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        return NotificationCompat.Builder(this, chId)
            .setContentTitle("FF Zone Overlay Aktif")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        overlayView?.let { wm.removeView(it) }
        tone?.release()
        tone = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
