package com.mlmvpn.scanner.ui.home

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.najishab.aether.core.TProxyService
import java.io.File
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

/** The Aether engine (CluvexStudio/Aether, AGPL-3.0) run as a SOCKS5 child process behind a TUN. */
object SoliAether {
    data class State(
        val up: Boolean = false,
        val busy: Boolean = false,
        val since: Long = 0L,
        val note: String? = null,
        val rx: Long = 0L,
        val tx: Long = 0L,
        val rxRate: Long = 0L,
        val txRate: Long = 0L,
    )

    val state = MutableStateFlow(State())
    val protocols = listOf("auto", "masque", "wireguard", "gool", "masque-h2")

    private fun prefs(c: Context) = c.getSharedPreferences("soli", Context.MODE_PRIVATE)
    fun protocol(c: Context): String = prefs(c).getString("aether_protocol", null) ?: "auto"
    fun setProtocol(c: Context, p: String) = prefs(c).edit().putString("aether_protocol", p).apply()

    private val lines = ArrayDeque<String>()

    @Synchronized
    fun log(line: String) {
        lines.addLast(line)
        while (lines.size > 250) lines.removeFirst()
    }

    @Synchronized
    fun logText(): String = lines.joinToString("\n")

    fun start(c: Context) {
        state.value = State(busy = true)
        val i = Intent(c, SoliAetherService::class.java)
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
    }

    fun stop(c: Context) {
        val s = state.value
        if (s.up || s.busy) {
            c.startService(Intent(c, SoliAetherService::class.java).setAction(SoliAetherService.STOP))
        }
    }
}

class SoliAetherService : VpnService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var engine: Process? = null
    private var tun: ParcelFileDescriptor? = null
    private var tunnelRunning = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            finish(null)
            return START_NOT_STICKY
        }
        startForeground(7411, notification())
        job?.cancel()
        job = scope.launch {
            try {
                connect()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                finish(e.message ?: e.javaClass.simpleName)
            }
        }
        return START_NOT_STICKY
    }

    // Another VPN took over, or the user revoked permission.
    override fun onRevoke() = finish(null)

    override fun onDestroy() {
        scope.cancel()
        cleanup()
        super.onDestroy()
    }

    private suspend fun connect() {
        val chosen = SoliAether.protocol(this)
        val ladder = if (chosen == "auto") listOf("wireguard", "gool", "masque", "masque-h2") else listOf(chosen)
        val timeout = 150_000L
        for (protocol in ladder) {
            cleanup()
            delay(500)
            SoliAether.state.value = SoliAether.State(busy = true, note = protocol)
            SoliAether.log("--- trying $protocol")
            start(protocol)
            val deadline = System.currentTimeMillis() + timeout
            var working = false
            while (!working && engine?.isAlive == true && System.currentTimeMillis() < deadline) {
                delay(1_000)
                working = probe()
            }
            SoliAether.log("--- $protocol: working=$working engineAlive=${engine?.isAlive}")
            if (working) {
                openTunnel()
                monitor(protocol)
                return
            }
        }
        finish("no route worked")
    }

    private fun start(protocol: String) {
        val bin = File(applicationInfo.nativeLibraryDir, "libsoliaether.so")
        check(bin.exists()) { "Aether core is missing from this build" }
        val dir = File(filesDir, "aether").apply { mkdirs() }
        val args = mutableListOf(bin.absolutePath)
        when (protocol) {
            "wireguard" -> args += "--wg"
            "gool" -> args += "--gool"
            else -> args += "--masque"
        }
        args += listOf("--balanced", "-4", "--quick-reconnect")
        val builder = ProcessBuilder(args).directory(dir).redirectErrorStream(true)
        builder.environment().apply {
            put("AETHER_MASQUE_HTTP2", if (protocol == "masque-h2") "1" else "0")
            put("HOME", dir.absolutePath)
            put("TMPDIR", dir.absolutePath)
        }
        val process = builder.start()
        engine = process
        // The pipe must be drained or the engine blocks on a full buffer.
        Thread {
            runCatching { process.inputStream.bufferedReader().forEachLine { SoliAether.log(it) } }
        }.apply { isDaemon = true }.start()
    }

    /** A connection through the SOCKS port to a literal address, like the original app's check. */
    private fun probe(): Boolean = listOf("1.1.1.1", "8.8.8.8").any { target ->
        runCatching {
            Socket(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", 1819))).use { s ->
                s.connect(InetSocketAddress(target, 443), 6_000)
            }
            true
        }.getOrDefault(false)
    }

    @Synchronized
    private fun openTunnel() {
        check(TProxyService.available) { "Aether tunnel library failed to load" }
        val builder = Builder()
            .setSession("SoliVPN Aether")
            .setMtu(1280)
            .addAddress("10.10.14.1", 30)
            .addRoute("0.0.0.0", 0)
            .addAddress("fc00::10:10:14:1", 126)
            .addRoute("::", 0)
            .addDnsServer("1.1.1.1")
            .addDnsServer("8.8.8.8")
        // Keeps the engine's own sockets off the tunnel.
        builder.addDisallowedApplication(packageName)
        if (Build.VERSION.SDK_INT >= 29) builder.setMetered(false)
        val pfd = checkNotNull(builder.establish()) { "Could not create the VPN interface" }
        tun = pfd
        val config = File(filesDir, "aether-hev.yaml")
        config.writeText(
            """
            tunnel:
              mtu: 1280
              ipv4: 10.10.14.1
              ipv6: 'fc00::10:10:14:1'
            socks5:
              address: 127.0.0.1
              port: 1819
              udp: 'udp'
            misc:
              task-stack-size: 86016
              connect-timeout: 5000
              tcp-read-write-timeout: 300000
              udp-read-write-timeout: 120000
              log-level: warn
            """.trimIndent(),
        )
        check(TProxyService.TProxyStartService(config.absolutePath, pfd.fd)) { "Aether tunnel did not start" }
        tunnelRunning = true
    }

    private suspend fun monitor(protocol: String) {
        val since = System.currentTimeMillis()
        var lastRx = 0L
        var lastTx = 0L
        while (engine?.isAlive == true) {
            val stats = runCatching { TProxyService.TProxyGetStats() }.getOrNull()
            val tx = stats?.getOrNull(1) ?: 0L
            val rx = stats?.getOrNull(3) ?: 0L
            currentCoroutineContext().ensureActive()
            SoliAether.state.value = SoliAether.State(
                up = true, since = since, note = protocol, rx = rx, tx = tx,
                rxRate = (rx - lastRx).coerceAtLeast(0), txRate = (tx - lastTx).coerceAtLeast(0),
            )
            lastRx = rx
            lastTx = tx
            delay(1_000)
        }
        finish("engine stopped")
    }

    @Synchronized
    private fun cleanup() {
        if (tunnelRunning) runCatching { TProxyService.TProxyStopService() }
        tunnelRunning = false
        runCatching { tun?.close() }
        tun = null
        engine?.destroy()
        engine = null
    }

    private fun finish(error: String?) {
        if (error != null) SoliAether.log("--- stopped: $error")
        job?.cancel()
        cleanup()
        SoliAether.state.value = SoliAether.State(note = error)
        stopForeground(true)
        stopSelf()
    }

    private fun notification(): Notification {
        val channel = "soli_aether"
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(channel, "SoliVPN Aether", NotificationManager.IMPORTANCE_LOW))
        }
        @Suppress("DEPRECATION")
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, channel) else Notification.Builder(this)
        return builder.setContentTitle("SoliVPN").setContentText("Aether")
            .setSmallIcon(android.R.drawable.ic_lock_lock).setOngoing(true).build()
    }

    companion object {
        const val STOP = "soli.aether.STOP"
    }
}
