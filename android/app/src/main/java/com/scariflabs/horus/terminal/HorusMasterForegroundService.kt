package com.scariflabs.horus.terminal

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat

/**
 * Keeps an already-authenticated HORUS-MASTER lease alive while HORUS is
 * backgrounded. It never restores a grant after process death or reboot.
 */
class HorusMasterForegroundService : Service() {
  private val handler = Handler(Looper.getMainLooper())
  private val leaseMonitor = object : Runnable {
    override fun run() {
      if (!HorusMasterRuntime.gate(this@HorusMasterForegroundService).isActive()) {
        HorusMasterRuntime.gate(this@HorusMasterForegroundService).revoke()
        stopForegroundCompat()
        stopSelf()
        return
      }
      val remaining = HorusMasterRuntime.gate(this@HorusMasterForegroundService).remainingGrantMs()
      if (remaining != null) {
        handler.postDelayed(this, remaining.coerceAtLeast(1L))
      }
    }
  }

  override fun onCreate() {
    super.onCreate()
    createChannel()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      HorusMasterRuntime.gate(this).revoke()
      stopForegroundCompat()
      stopSelf(startId)
      return START_NOT_STICKY
    }

    val gate = HorusMasterRuntime.gate(this)
    if (!gate.isActive() || !notificationsAllowed()) {
      gate.revoke()
      stopSelf(startId)
      return START_NOT_STICKY
    }

    return try {
      startForeground(NOTIFICATION_ID, buildNotification())
      handler.removeCallbacks(leaseMonitor)
      val remaining = gate.remainingGrantMs()
      if (remaining != null) {
        handler.postDelayed(leaseMonitor, remaining.coerceAtLeast(1L))
      }
      START_NOT_STICKY
    } catch (_: RuntimeException) {
      gate.revoke()
      stopSelf(startId)
      START_NOT_STICKY
    }
  }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onDestroy() {
    handler.removeCallbacks(leaseMonitor)
    HorusMasterRuntime.gate(this).revoke()
    stopForegroundCompat()
    super.onDestroy()
  }

  private fun notificationsAllowed(): Boolean =
    (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled()

  private fun createChannel() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val manager = getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(
      NotificationChannel(CHANNEL_ID, "HORUS-MASTER", NotificationManager.IMPORTANCE_LOW).apply {
        description = "Indica que el modo de administración HORUS-MASTER está activo."
        setShowBadge(false)
      },
    )
  }

  private fun buildNotification(): Notification {
    val stopIntent = Intent(this, HorusMasterForegroundService::class.java).setAction(ACTION_STOP)
    val stopPendingIntent = PendingIntent.getService(
      this,
      REQUEST_STOP,
      stopIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    return NotificationCompat.Builder(this, CHANNEL_ID)
      .setSmallIcon(android.R.drawable.ic_lock_lock)
      .setContentTitle("HORUS-MASTER activo")
      .setContentText("La autorización está activa en segundo plano.")
      .setCategory(NotificationCompat.CATEGORY_SERVICE)
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .addAction(android.R.drawable.ic_menu_close_clear_cancel, "DESACTIVAR", stopPendingIntent)
      .build()
  }

  private fun stopForegroundCompat() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      stopForeground(STOP_FOREGROUND_REMOVE)
    } else {
      @Suppress("DEPRECATION")
      stopForeground(true)
    }
  }

  companion object {
    const val ACTION_STOP = "com.scariflabs.horus.action.HORUS_MASTER_STOP"
    private const val CHANNEL_ID = "horus_master_active"
    private const val NOTIFICATION_ID = 7402
    private const val REQUEST_STOP = 7403
    }
}
