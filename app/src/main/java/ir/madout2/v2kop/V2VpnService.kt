package ir.madout2.v2kop

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.TrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.Os
import androidx.core.app.NotificationCompat
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray

class V2VpnService : VpnService() {

    private var core: CoreController? = null
    private var tunFd: Int = -1
    private val lock = Any()

    private val notifLock = Any()
    @Volatile
    private var statsRun = false
    private var statsThread: Thread? = null

    private val handler = object : CoreCallbackHandler {
        override fun startup(): Long = 0L
        override fun shutdown(): Long = 0L
        override fun onEmitStatus(code: Long, msg: String?): Long = 0L
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Thread {
                teardown()
                stopSelf()
            }.start()
            return START_NOT_STICKY
        }
        val link = intent?.getStringExtra(EXTRA_LINK)
        if (link.isNullOrEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        VpnState.error = ""
        VpnState.conn = Conn.CONNECTING
        Thread { connect(link) }.start()
        return START_NOT_STICKY
    }

    private fun connect(link: String) {
        synchronized(lock) {
            try {
                teardownLocked()
                val cfg = ConfigBuilder.build(link)
                    ?: throw IllegalArgumentException("Invalid config")

                val b = Builder()
                    .setSession("V2 KOP")
                    .setMtu(1500)
                    .addAddress("172.19.0.1", 30)
                    .addRoute("0.0.0.0", 0)
                    .addDnsServer("1.1.1.1")
                    .addDnsServer("8.8.8.8")
                try {
                    b.addDisallowedApplication(packageName)
                } catch (e: Exception) {
                }

                val pfd = b.establish()
                    ?: throw IllegalStateException("VPN permission is missing")

                try {
                    go.Seq.setContext(applicationContext)
                } catch (t: Throwable) {
                }
                Libv2ray.initCoreEnv(filesDir.absolutePath, "")
                val c = Libv2ray.newCoreController(handler)
                core = c

                val fd = pfd.detachFd()
                tunFd = fd
                c.startLoop(cfg, fd)

                VpnState.startedAt = System.currentTimeMillis()
                VpnState.conn = Conn.ON

                try {
                    val parsed = ConfigBuilder.parse(link)
                    val name = if (parsed != null) parsed.name.ifBlank { parsed.host } else ""
                    startStats(name)
                } catch (e: Throwable) {
                }
            } catch (e: Throwable) {
                teardownLocked()
                VpnState.error = e.message ?: "Error"
                VpnState.conn = Conn.ERROR
                stopSelf()
            }
        }
    }

    private fun startStats(name: String) {
        synchronized(notifLock) {
            statsRun = false
        }
        statsThread?.interrupt()
        statsRun = true
        val t = Thread {
            val uid = Process.myUid()
            val baseRx = maxOf(TrafficStats.getUidRxBytes(uid), 0L)
            val baseTx = maxOf(TrafficStats.getUidTxBytes(uid), 0L)
            var lastRx = baseRx
            var lastTx = baseTx
            try {
                postNotification(name, 0L, 0L, 0L, 0L)
            } catch (e: Throwable) {
            }
            while (statsRun) {
                try {
                    Thread.sleep(2000)
                } catch (e: InterruptedException) {
                    break
                }
                if (!statsRun) break
                val rx = maxOf(TrafficStats.getUidRxBytes(uid), 0L)
                val tx = maxOf(TrafficStats.getUidTxBytes(uid), 0L)
                val speedRx = maxOf(rx - lastRx, 0L) / 2
                val speedTx = maxOf(tx - lastTx, 0L) / 2
                lastRx = rx
                lastTx = tx
                try {
                    postNotification(
                        name, speedRx, speedTx,
                        maxOf(rx - baseRx, 0L), maxOf(tx - baseTx, 0L)
                    )
                } catch (e: Throwable) {
                }
            }
        }
        t.isDaemon = true
        statsThread = t
        t.start()
    }

    private fun postNotification(
        name: String,
        speedRx: Long,
        speedTx: Long,
        totalRx: Long,
        totalTx: Long
    ) {
        val fa = getSharedPreferences("v2kop", Context.MODE_PRIVATE).getBoolean("fa", true)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                if (fa) "وضعیت اتصال" else "Connection status",
                NotificationManager.IMPORTANCE_LOW
            )
            ch.setShowBadge(false)
            nm.createNotificationChannel(ch)
        }

        val total = totalRx + totalTx
        val pctDown = if (total > 0L) (totalRx * 100 / total).toInt() else 0
        val pctUp = if (total > 0L) 100 - pctDown else 0
        val elapsed = (System.currentTimeMillis() - VpnState.startedAt) / 1000

        val line1 = "↓ " + fmtSpeed(speedRx) + "    ↑ " + fmtSpeed(speedTx)
        val line2 = if (fa) {
            "دانلود " + fmtBytes(totalRx) + " (" + pctDown + "٪)  ·  آپلود " + fmtBytes(totalTx) + " (" + pctUp + "٪)"
        } else {
            "Download " + fmtBytes(totalRx) + " (" + pctDown + "%)  ·  Upload " + fmtBytes(totalTx) + " (" + pctUp + "%)"
        }
        val line3 = (if (fa) "مدت اتصال: " else "Time: ") + fmtTime(elapsed)
        val big = line1 + "\n" + line2 + "\n" + line3

        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val launch = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent(this, MainActivity::class.java)
        val open = PendingIntent.getActivity(this, 0, launch, flags)
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, V2VpnService::class.java).setAction(ACTION_STOP),
            flags
        )
        val large = try {
            BitmapFactory.decodeResource(resources, R.mipmap.ic_launcher)
        } catch (e: Throwable) {
            null
        }

        val title = if (fa) "متصل شد" else "Connected"
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_vpn)
            .setLargeIcon(large)
            .setContentTitle("V2 KOP")
            .setContentText(if (name.isNotEmpty()) title + " · " + name else title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open)
            .addAction(0, if (fa) "قطع اتصال" else "Disconnect", stop)
            .build()

        synchronized(notifLock) {
            if (!statsRun) return
            nm.notify(NOTIF_ID, n)
        }
    }

    private fun cancelNotification() {
        synchronized(notifLock) {
            statsRun = false
            try {
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(NOTIF_ID)
            } catch (e: Throwable) {
            }
        }
        statsThread?.interrupt()
        statsThread = null
    }

    private fun closeTun() {
        val fd = tunFd
        tunFd = -1
        if (fd < 0) return
        try {
            val target = Os.readlink("/proc/self/fd/" + fd)
            if (target.contains("tun")) {
                ParcelFileDescriptor.adoptFd(fd).close()
            }
        } catch (e: Throwable) {
        }
    }

    private fun teardownLocked() {
        try {
            core?.stopLoop()
        } catch (e: Throwable) {
        }
        core = null
        closeTun()
        cancelNotification()
    }

    private fun teardown() {
        synchronized(lock) {
            teardownLocked()
            if (VpnState.conn != Conn.ERROR) VpnState.conn = Conn.OFF
        }
    }

    override fun onRevoke() {
        Thread {
            teardown()
            stopSelf()
        }.start()
    }

    override fun onDestroy() {
        teardown()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "ir.madout2.v2kop.STOP"
        const val EXTRA_LINK = "link"
        const val CHANNEL_ID = "vpn_status"
        const val NOTIF_ID = 1
    }
}
