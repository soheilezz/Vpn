package com.mlmvpn.scanner.ui.home

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.mlmvpn.scanner.store.tr
import com.mlmvpn.scanner.widget.WidgetConnect
import com.mlmvpn.scanner.widget.WidgetConnectService
import com.mlmvpn.scanner.widget.WidgetLive
import com.mlmvpn.scanner.widget.WidgetMethods
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

/** Tries engines one by one and stays on the first that connects; remembers it per network type. */
object SoliSmart {
    /** Non-null while searching or after a failed search. */
    val note = MutableStateFlow<String?>(null)
    val running = MutableStateFlow(false)
    /** What happened to each engine in the last search, shown beside its name. */
    val results = MutableStateFlow<Map<String, String>>(emptyMap())

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private val order = listOf(
        "warp", "aether", "psiphon", "lantern", "nodes", "masque", "warp_on_warp", "wireguard", "geph", "tor", "proton",
        "amnezia", "urnetwork", "quick", "mae", "flux", "fenix", "github", "vpngate", "outline", "openvpn", "npv",
    )

    private fun network(c: Context): String {
        val cm = c.getSystemService(ConnectivityManager::class.java)
        val caps = cm.allNetworks.mapNotNull { cm.getNetworkCapabilities(it) }
        return if (caps.any { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && !it.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }) "wifi" else "cell"
    }

    fun cancel(c: Context) {
        job?.cancel()
        job = null
        running.value = false
        note.value = null
        stopAll(c)
    }

    private fun stopAll(c: Context) {
        SoliAether.stop(c)
        val conn = WidgetLive.conn.value
        if (conn.up || conn.busy) WidgetConnect.disconnect(c)
    }

    /** VPN permission must already be granted. */
    fun start(context: Context, onFound: (String) -> Unit) {
        val c = context.applicationContext
        job?.cancel()
        running.value = true
        job = scope.launch {
            val prefs = c.getSharedPreferences("soli", Context.MODE_PRIVATE)
            val key = "smart_" + network(c)
            val best = prefs.getString(key, null)
            val list = (listOfNotNull(best) + order).distinct()
                .filter { it == "aether" || WidgetMethods.isMethod(it) }
            for ((index, id) in list.withIndex()) {
                note.value = tr("امتحان ", "Trying ") + id + " (${index + 1}/${list.size})"
                stopAll(c)
                withTimeoutOrNull(8_000) {
                    while (WidgetLive.conn.value.let { it.up || it.busy } || SoliAether.state.value.let { it.up || it.busy }) delay(300)
                }
                delay(800)
                val begun = System.currentTimeMillis()
                val ok = attempt(c, id)
                val seconds = (System.currentTimeMillis() - begun) / 1000
                results.value = results.value + (id to if (ok) "✔ ${seconds}s" else "✗")
                if (ok) {
                    android.widget.Toast.makeText(c, tr("✔ وصل شد با ", "✔ Connected with ") + id, android.widget.Toast.LENGTH_LONG).show()
                    prefs.edit().putString(key, id).apply()
                    note.value = null
                    running.value = false
                    onFound(id)
                    return@launch
                }
            }
            stopAll(c)
            note.value = tr("هیچ‌کدام وصل نشد", "Nothing connected")
            android.widget.Toast.makeText(c, tr("هیچ موتوری وصل نشد", "No engine connected"), android.widget.Toast.LENGTH_LONG).show()
            running.value = false
        }
    }

    private suspend fun attempt(c: Context, id: String): Boolean {
        val aether = id == "aether"
        val started = runCatching {
            if (aether) SoliAether.start(c) else WidgetConnectService.start(c, id, null)
        }.isSuccess
        if (!started) return false
        val limit = if (aether) 180_000L else 35_000L
        val begin = System.currentTimeMillis()
        while (System.currentTimeMillis() - begin < limit) {
            delay(1_000)
            val up: Boolean
            val busy: Boolean
            if (aether) {
                val s = SoliAether.state.value
                up = s.up
                busy = s.busy
            } else {
                val s = WidgetLive.conn.value
                up = s.up && s.method == id
                busy = s.busy
            }
            if (up) {
                // A connection that drops straight away does not count.
                delay(4_000)
                return if (aether) SoliAether.state.value.up else WidgetLive.conn.value.let { it.up && it.method == id }
            }
            if (!busy && System.currentTimeMillis() - begin > 10_000) return false
        }
        return false
    }
}
