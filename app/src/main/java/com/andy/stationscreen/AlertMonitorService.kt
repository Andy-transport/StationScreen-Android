package com.andy.stationscreen

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

/// 设备软件定位结果（仅内存保存，不写 SharedPreferences）。
data class AlertFix(
    val lat: Double,
    val lon: Double,
    val accuracy: Float?,
    val atMs: Long,
    val source: String, // "device" 单次定位 / "native" 后台前景服务
    val provider: String,
    val fromBackground: Boolean
)

/// 05 后台预警监测：轻量 location 类型前台服务，低功耗定位间隔 + 低打扰常驻通知。
/// 不申请 ACCESS_BACKGROUND_LOCATION；不接入任何厂商私有 SDK；不保证锁屏 / 各品牌胶囊 / 灵动岛展示。
class AlertMonitorService : Service() {

    companion object {
        const val CHANNEL_ID = "alert_monitor"
        const val CHANNEL_NAME = "知轨 · 列车预警"
        const val NOTIF_ID = 55051
        const val ACTION_STOP = "com.andy.stationscreen.action.ALERT_MONITOR_STOP"
        private const val UPDATE_INTERVAL_MS = 20_000L
        private const val UPDATE_DISTANCE_M = 50f

        @Volatile
        var running: Boolean = false
            private set

        @Volatile
        var lastFix: AlertFix? = null

        @Volatile
        var onFix: ((AlertFix) -> Unit)? = null

        @Volatile
        var onRunningChanged: ((Boolean) -> Unit)? = null

        @Volatile
        private var lastSummary: String = "正在获取设备软件定位…（估算 · 非实时）"

        fun ensureChannel(context: Context): NotificationManager {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val existing = nm.getNotificationChannel(CHANNEL_ID)
                if (existing != null && existing.name != CHANNEL_NAME) {
                    // 覆盖安装后把旧渠道名同步为「知轨 · 列车预警」
                    nm.deleteNotificationChannel(CHANNEL_ID)
                }
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val ch = NotificationChannel(
                        CHANNEL_ID,
                        CHANNEL_NAME,
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "后台监测时的低打扰常驻通知（阈值与最近命中车次估算摘要，非实时）"
                        setShowBadge(false)
                        enableLights(false)
                        enableVibration(false)
                        setSound(null, null)
                    }
                    nm.createNotificationChannel(ch)
                }
            }
            return nm
        }

        fun buildNotification(context: Context, summary: String): Notification {
            ensureChannel(context)
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val stopIntent = Intent(context, AlertMonitorService::class.java).apply { action = ACTION_STOP }
            val stopPi = PendingIntent.getService(
                context, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("知轨 · 列车预警")
                .setContentText(summary)
                .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(pi)
                .addAction(0, "停止监测", stopPi)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            return builder.build()
        }

        fun start(context: Context): Boolean {
            if (!hasLocationPermission(context)) return false
            val intent = Intent(context, AlertMonitorService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
                return true
            } catch (_: Exception) {
                return false
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, AlertMonitorService::class.java))
            } catch (_: Exception) {
            }
            running = false
        }

        fun updateSummary(context: Context, summary: String) {
            lastSummary = summary
            if (!running) return
            try {
                val nm = ensureChannel(context)
                nm.notify(NOTIF_ID, buildNotification(context, summary))
            } catch (_: Exception) {
            }
        }

        fun hasLocationPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

        fun hasNotificationPermission(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private var locationManager: LocationManager? = null
    private var listener: LocationListener? = null
    private var activeProvider: String = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }
        val notif = buildNotification(this, lastSummary)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (_: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            onRunningChanged?.invoke(true)
        }
        startLocationUpdates()
        return START_STICKY
    }

    private fun startLocationUpdates() {
        val lm = locationManager ?: return
        if (!hasLocationPermission(this)) {
            updateSummary(this, "未授予定位权限，无法后台监测")
            return
        }
        if (listener != null) return
        val provider = pickProvider(lm)
        if (provider == null) {
            updateSummary(this, "设备当前无可用定位提供者（GPS / 网络定位均已关闭）")
            return
        }
        activeProvider = provider
        val l = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                val fix = AlertFix(
                    lat = location.latitude,
                    lon = location.longitude,
                    accuracy = if (location.hasAccuracy()) location.accuracy else null,
                    atMs = System.currentTimeMillis(),
                    source = "native",
                    provider = location.provider ?: activeProvider,
                    fromBackground = true
                )
                lastFix = fix
                onFix?.invoke(fix)
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
            }

            override fun onProviderEnabled(provider: String) {
            }

            override fun onProviderDisabled(provider: String) {
                if (provider == activeProvider) {
                    stopUpdates()
                    startLocationUpdates()
                }
            }
        }
        try {
            lm.requestLocationUpdates(provider, UPDATE_INTERVAL_MS, UPDATE_DISTANCE_M, l, Looper.getMainLooper())
            listener = l
        } catch (_: SecurityException) {
            updateSummary(this, "缺少定位权限，无法后台监测")
        } catch (_: Exception) {
            updateSummary(this, "设备暂不可用，无法后台定位")
        }
    }

    private fun pickProvider(lm: LocationManager): String? {
        val candidates = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        for (p in candidates) {
            if (p == LocationManager.GPS_PROVIDER && !fine) continue
            try {
                if (lm.isProviderEnabled(p)) {
                    if (p != LocationManager.PASSIVE_PROVIDER || lm.allProviders.contains(p)) return p
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun stopUpdates() {
        val l = listener ?: return
        try {
            locationManager?.removeUpdates(l)
        } catch (_: Exception) {
        }
        listener = null
    }

    private fun stopForegroundCompat() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        stopUpdates()
        val wasRunning = running
        running = false
        if (wasRunning) onRunningChanged?.invoke(false)
        super.onDestroy()
    }
}

/// 单次设备软件定位（用户点击「获取软件定位」后请求一次；12 秒超时；不自动请求、不后台）。
class AlertLocationClient(private val context: Context) {

    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
    private val handler = Handler(Looper.getMainLooper())
    private var listener: LocationListener? = null
    private var timeout: Runnable? = null

    fun hasPermission(): Boolean = AlertMonitorService.hasLocationPermission(context)

    private fun pickProvider(): String? {
        val m = lm ?: return null
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val candidates = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        for (p in candidates) {
            if (p == LocationManager.GPS_PROVIDER && !fine) continue
            try {
                if (m.isProviderEnabled(p)) return p
            } catch (_: Exception) {
            }
        }
        return null
    }

    /// 结果回调在主线程：status ∈ ok / denied / unavailable / timeout。
    fun requestOnce(onResult: (AlertFix?, String) -> Unit) {
        cancel()
        if (!hasPermission()) {
            onResult(null, "denied")
            return
        }
        val m = lm
        val provider = pickProvider()
        if (m == null || provider == null) {
            onResult(null, "unavailable")
            return
        }
        var done = false
        fun finish(fix: AlertFix?, status: String) {
            if (done) return
            done = true
            cancel()
            onResult(fix, status)
        }
        val l = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                finish(
                    AlertFix(
                        lat = location.latitude,
                        lon = location.longitude,
                        accuracy = if (location.hasAccuracy()) location.accuracy else null,
                        atMs = System.currentTimeMillis(),
                        source = "device",
                        provider = location.provider ?: provider,
                        fromBackground = false
                    ),
                    "ok"
                )
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {
            }

            override fun onProviderEnabled(provider: String) {
            }

            override fun onProviderDisabled(provider: String) {
                finish(null, "unavailable")
            }
        }
        try {
            m.requestLocationUpdates(provider, 0L, 0f, l, Looper.getMainLooper())
            listener = l
            val t = Runnable { finish(null, "timeout") }
            timeout = t
            handler.postDelayed(t, 12_000L)
        } catch (_: SecurityException) {
            finish(null, "denied")
        } catch (_: Exception) {
            finish(null, "unavailable")
        }
    }

    fun cancel() {
        listener?.let {
            try {
                lm?.removeUpdates(it)
            } catch (_: Exception) {
            }
        }
        listener = null
        timeout?.let { handler.removeCallbacks(it) }
        timeout = null
    }
}
