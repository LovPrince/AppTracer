package com.princeyy.ghosttracker.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.princeyy.ghosttracker.FreeFireTraceActivity
import com.princeyy.ghosttracker.R
import com.princeyy.ghosttracker.forensics.FreeFireTraceEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Lightweight Foreground Service that continuously polls Free Fire India / Free Fire MAX
 * and concurrent background runners every 2 seconds while gameplay is active.
 */
class FreeFireTraceService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null

    companion object {
        const val CHANNEL_ID = "ghosttrack_ff_trace"
        const val NOTIF_ID = 9042
        const val ACTION_STOP = "com.princeyy.ghosttracker.STOP_FF_TRACE"

        fun start(context: Context) {
            val intent = Intent(context, FreeFireTraceService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FreeFireTraceService::class.java))
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        createNotificationChannel()
        val notif = buildNotification("Monitoring Free Fire India & MAX background runners…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }

        FreeFireTraceEngine.isServiceRunning = true

        if (monitorJob?.isActive != true) {
            monitorJob = serviceScope.launch {
                while (isActive) {
                    try {
                        val snap = FreeFireTraceEngine.pollLiveTrace(applicationContext)
                        val activeGames = snap.targets.filter {
                            it.state == FreeFireTraceEngine.TargetState.FOREGROUND_ACTIVE ||
                                it.state == FreeFireTraceEngine.TargetState.BACKGROUND_RUNNING
                        }
                        val statusLine = if (activeGames.isNotEmpty()) {
                            "${activeGames.joinToString { it.displayName }} • ${snap.concurrentRunners.size} BG runners"
                        } else {
                            "Standby • ${snap.concurrentRunners.size} BG runners • ${snap.timeline.size} events"
                        }
                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                        nm?.notify(NOTIF_ID, buildNotification(statusLine))
                    } catch (_: Throwable) { }
                    delay(2000L)
                }
            }
        }

        return START_STICKY
    }

    override fun onDestroy() {
        FreeFireTraceEngine.isServiceRunning = false
        monitorJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Free Fire Real-Time BG Trace",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Live trace monitor for Free Fire India / Free Fire MAX"
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = Intent(this, FreeFireTraceActivity::class.java)
        val openPi = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, FreeFireTraceService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ghost)
            .setContentTitle("🎯 GhostTrack Free Fire BG Trace")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openPi)
            .addAction(0, "Stop", stopPi)
            .build()
    }
}
