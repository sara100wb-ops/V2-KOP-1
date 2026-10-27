package ir.madout2.v2kop

import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.system.Os
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray

class V2VpnService : VpnService() {

    private var core: CoreController? = null
    private var tunFd: Int = -1
    private val lock = Any()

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
            } catch (e: Throwable) {
                teardownLocked()
                VpnState.error = e.message ?: "Error"
                VpnState.conn = Conn.ERROR
                stopSelf()
            }
        }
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
    }
}
