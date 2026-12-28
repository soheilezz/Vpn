package com.mlmvpn.scanner.ui.home

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mlmvpn.scanner.store.tr
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

data class DnsEntry(val name: String, val first: String, val second: String)

/** Changes only the phone's DNS through an empty VPN: no traffic is routed or relayed. */
object SoliDns {
    val active = MutableStateFlow<String?>(null)

    val list = listOf(
        DnsEntry("Radar Game", "10.202.10.10", "10.202.10.11"),
        DnsEntry("Electro", "78.157.42.100", "78.157.42.101"),
        DnsEntry("Shecan", "178.22.122.100", "185.51.200.2"),
        DnsEntry("403", "10.202.10.202", "10.202.10.102"),
        DnsEntry("Begzar", "185.55.226.26", "185.55.225.25"),
        DnsEntry("Shatel", "85.15.1.14", "85.15.1.15"),
        DnsEntry("Pishgaman", "5.202.100.100", "5.202.100.101"),
        DnsEntry("Cloudflare", "1.1.1.1", "1.0.0.1"),
        DnsEntry("Google", "8.8.8.8", "8.8.4.4"),
        DnsEntry("Quad9", "9.9.9.9", "149.112.112.112"),
        DnsEntry("AdGuard", "94.140.14.14", "94.140.15.15"),
        DnsEntry("OpenDNS", "208.67.222.222", "208.67.220.220"),
        DnsEntry("Shelter", "94.103.125.157", "94.103.125.158"),
        DnsEntry("Shelter 2", "185.86.136.241", "185.86.136.242"),
        DnsEntry("Vanilla", "10.202.10.100", "10.202.10.101"),
        DnsEntry("Mokhaberat (DCI)", "217.218.127.127", "217.218.155.155"),
        DnsEntry("IRANET", "194.225.152.10", "194.225.152.12"),
        DnsEntry("CleanBrowsing", "185.228.168.9", "185.228.169.9"),
        DnsEntry("Control D", "76.76.2.0", "76.76.10.0"),
        DnsEntry("DNS.SB", "185.222.222.222", "45.11.45.11"),
        DnsEntry("Yandex", "77.88.8.8", "77.88.8.1"),
        DnsEntry("Comodo", "8.26.56.26", "8.20.247.20"),
        DnsEntry("Verisign", "64.6.64.6", "64.6.65.6"),
        DnsEntry("Level3", "4.2.2.1", "4.2.2.2"),
        DnsEntry("Neustar", "156.154.70.1", "156.154.71.1"),
        DnsEntry("NextDNS", "45.90.28.0", "45.90.30.0"),
        DnsEntry("AliDNS", "223.5.5.5", "223.6.6.6"),
    )

    fun custom(c: Context): DnsEntry? {
        val parts = c.getSharedPreferences("soli", Context.MODE_PRIVATE).getString("dns_custom", "")!!
            .split(' ', ',', '\n').filter { it.matches(Regex("""\d{1,3}(\.\d{1,3}){3}""")) }
        return parts.firstOrNull()?.let { DnsEntry("Custom", it, parts.getOrElse(1) { _ -> it }) }
    }

    /** Milliseconds for one A lookup, or null when the server does not answer. */
    fun ping(server: String): Long? = runCatching {
        val query = byteArrayOf(0x12, 0x34, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0) +
            byteArrayOf(6) + "google".toByteArray() + byteArrayOf(3) + "com".toByteArray() + byteArrayOf(0, 0, 1, 0, 1)
        DatagramSocket().use { s ->
            s.soTimeout = 2500
            val start = System.nanoTime()
            s.send(DatagramPacket(query, query.size, InetAddress.getByName(server), 53))
            s.receive(DatagramPacket(ByteArray(512), 512))
            (System.nanoTime() - start) / 1_000_000
        }
    }.getOrNull()

    fun start(c: Context, e: DnsEntry) {
        c.startService(
            Intent(c, SoliDnsService::class.java).putExtra("name", e.name).putExtra("first", e.first).putExtra("second", e.second),
        )
    }

    fun stop(c: Context) {
        c.startService(Intent(c, SoliDnsService::class.java).setAction("stop"))
    }
}

class SoliDnsService : VpnService() {
    private var tun: ParcelFileDescriptor? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val first = intent?.getStringExtra("first")
        if (intent == null || intent.action == "stop" || first == null) {
            close()
            return START_NOT_STICKY
        }
        val pfd = runCatching {
            Builder()
                .setSession("SoliVPN DNS")
                .addAddress("10.111.222.2", 32)
                .addDnsServer(first)
                .addDnsServer(intent.getStringExtra("second") ?: first)
                .allowFamily(OsConstants.AF_INET)
                .allowFamily(OsConstants.AF_INET6)
                .allowBypass()
                .establish()
        }.getOrNull()
        runCatching { tun?.close() }
        tun = pfd
        SoliDns.active.value = if (pfd != null) intent.getStringExtra("name") else null
        if (pfd == null) stopSelf()
        return START_NOT_STICKY
    }

    private fun close() {
        runCatching { tun?.close() }
        tun = null
        SoliDns.active.value = null
        stopSelf()
    }

    override fun onRevoke() = close()

    override fun onDestroy() {
        runCatching { tun?.close() }
        SoliDns.active.value = null
        super.onDestroy()
    }
}

@Composable
fun SoliDnsDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val active by SoliDns.active.collectAsState()
    var pings by remember { mutableStateOf(emptyMap<String, Long?>()) }
    var custom by remember {
        mutableStateOf(context.getSharedPreferences("soli", Context.MODE_PRIVATE).getString("dns_custom", "")!!)
    }
    var pending by remember { mutableStateOf<DnsEntry?>(null) }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) pending?.let { SoliDns.start(context, it) }
    }
    val gold = Color(0xFFF0B354)
    val neon = Color(0xFF46FF98)
    val shape = RoundedCornerShape(24.dp)
    val entries = SoliDns.list + listOfNotNull(SoliDns.custom(context).takeIf { custom.isNotBlank() })

    fun use(e: DnsEntry) {
        pending = e
        val prepare = runCatching { VpnService.prepare(context) }.getOrNull()
        if (prepare != null) runCatching { consent.launch(prepare) } else SoliDns.start(context, e)
    }

    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.85f).clip(shape).background(Color(0xFF14110D))
                .border(2.dp, Color(0xFF8A6A3A), shape).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(tr("DNS بازی و تحریم‌شکن", "Game DNS"), color = gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onClose) { Text("✕", color = gold) }
            }
            Text(
                tr("فقط DNS عوض می‌شود و VPN دیگر قطع می‌شود", "Only DNS changes; any other VPN is turned off"),
                color = Color.Gray, fontSize = 11.sp,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = {
                    scope.launch {
                        pings = emptyMap()
                        entries.map { e ->
                            async(Dispatchers.IO) { e.name to SoliDns.ping(e.first) }
                        }.forEach { pings = pings + it.await() }
                    }
                }) { Text(tr("⚡ تست پینگ", "⚡ Test ping"), color = neon) }
                if (active != null) TextButton(onClick = { SoliDns.stop(context) }) {
                    Text(tr("خاموش: ", "Stop: ") + active, color = Color(0xFFFF6B6B))
                }
            }
            OutlinedTextField(
                value = custom,
                onValueChange = {
                    custom = it
                    context.getSharedPreferences("soli", Context.MODE_PRIVATE).edit().putString("dns_custom", it).apply()
                },
                label = { Text(tr("DNS دلخواه", "Custom DNS")) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
                modifier = Modifier.fillMaxWidth(),
            )
            LazyColumn(Modifier.weight(1f)) {
                items(entries) { e ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(e.name, color = if (active == e.name) neon else Color.White, fontSize = 14.sp)
                            Text(e.first, color = Color.Gray, fontSize = 11.sp)
                        }
                        if (pings.containsKey(e.name)) {
                            val ms = pings[e.name]
                            Text(if (ms != null) "$ms ms" else "✗", color = if (ms != null) neon else Color(0xFFFF6B6B), fontSize = 13.sp)
                        }
                        TextButton(onClick = { use(e) }) { Text(tr("استفاده", "Use"), color = gold) }
                    }
                }
            }
        }
    }
}
