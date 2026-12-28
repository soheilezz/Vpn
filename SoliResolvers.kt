package com.mlmvpn.scanner.ui.home

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mlmvpn.scanner.store.tr
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.random.Random
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** Finds DNS resolvers that answer TXT queries on this network, the kind a DNS tunnel needs. */
object SoliResolverScan {
    private val public = listOf(
        "1.1.1.1", "1.0.0.1", "8.8.8.8", "8.8.4.4", "9.9.9.9", "149.112.112.112",
        "208.67.222.222", "208.67.220.220", "94.140.14.14", "76.76.2.0", "4.2.2.4", "64.6.64.6",
        "178.22.122.100", "185.51.200.2", "10.202.10.202", "10.202.10.102", "78.157.42.100", "78.157.42.101",
        "185.55.226.26", "185.55.225.25",
    )

    fun saved(c: Context): List<String> =
        c.getSharedPreferences("soli", Context.MODE_PRIVATE).getString("resolvers", "")!!.lines().filter { it.isNotBlank() }

    private fun save(c: Context, list: List<String>) =
        c.getSharedPreferences("soli", Context.MODE_PRIVATE).edit().putString("resolvers", list.joinToString("\n")).apply()

    private val failures = java.util.concurrent.ConcurrentHashMap<String, Int>()

    private fun fail(why: String): Long? {
        failures.merge(why, 1, Int::plus)
        return null
    }

    fun why(): String = failures.entries.joinToString(", ") { "${it.key}: ${it.value}" }

    private fun query(server: String, type: Int): Long? = try {
        val id = Random.nextInt(0xFFFF)
        val out = java.io.ByteArrayOutputStream()
        // header: id, recursion desired, one question
        listOf(id shr 8, id and 255, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0).forEach { out.write(it) }
        for (label in listOf("google", "com")) {
            out.write(label.length)
            out.write(label.toByteArray())
        }
        listOf(0, 0, type, 0, 1).forEach { out.write(it) } // type, IN
        val bytes = out.toByteArray()
        DatagramSocket().use { socket ->
            socket.soTimeout = 2500
            val start = System.nanoTime()
            socket.send(DatagramPacket(bytes, bytes.size, InetAddress.getByName(server), 53))
            val buffer = ByteArray(1500)
            val answer = DatagramPacket(buffer, buffer.size)
            socket.receive(answer)
            val ms = (System.nanoTime() - start) / 1_000_000
            val sameId = buffer[0] == bytes[0] && buffer[1] == bytes[1]
            val noError = buffer[3].toInt() and 15 == 0
            val answers = (buffer[6].toInt() and 255) * 256 + (buffer[7].toInt() and 255)
            // A truncated reply still shows the resolver passes TXT.
            val truncated = buffer[2].toInt() and 2 != 0
            if (sameId && noError && (answers > 0 || truncated)) ms
            else fail("rcode ${buffer[3].toInt() and 15}")
        }
    } catch (e: Exception) {
        fail(e.javaClass.simpleName + (e.message?.let { " " + it.take(60) } ?: ""))
    }

    /** Accepts single addresses and /24 ranges, mixed with any other text. */
    fun parse(text: String): List<String> =
        Regex("""(\d{1,3}\.\d{1,3}\.\d{1,3})\.(\d{1,3})(/24)?""").findAll(text).flatMap { m ->
            val (base, last, range) = m.destructured
            if (range.isEmpty()) sequenceOf("$base.$last") else (1..254).asSequence().map { "$base.$it" }
        }.distinct().take(2048).toList()

    suspend fun scan(c: Context, extra: String, onProgress: (Int, Int, List<Pair<String, Long>>) -> Unit) {
        val targets = (parse(extra) + saved(c) + public).distinct()
        val found = mutableListOf<Pair<String, Long>>()
        var done = 0
        failures.clear()
        val gate = Semaphore(24)
        coroutineScope {
            targets.forEach { server ->
                launch {
                    // TXT is what a tunnel needs; A tells whether DNS answers at all.
                    val (ms, txt) = gate.withPermit {
                        withContext(Dispatchers.IO) {
                            val t = query(server, 16)
                            if (t != null) t to true else query(server, 1) to false
                        }
                    }
                    done++
                    if (ms != null) found += (if (txt) server else "$server (no TXT)") to ms
                    onProgress(done, targets.size, found.sortedBy { it.second })
                }
            }
        }
        if (found.isNotEmpty()) save(c, found.sortedBy { it.second }.map { it.first.substringBefore(' ') })
    }
}

@Composable
fun SoliResolverDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var extra by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf(emptyList<Pair<String, Long>>()) }
    var chosen by remember { mutableStateOf<DnsEntry?>(null) }
    val consent = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { res -> if (res.resultCode == android.app.Activity.RESULT_OK) chosen?.let { SoliDns.start(context, it) } }
    fun useAsDns(ip: String) {
        val entry = DnsEntry(ip, ip, ip)
        chosen = entry
        val prepare = runCatching { android.net.VpnService.prepare(context) }.getOrNull()
        if (prepare != null) runCatching { consent.launch(prepare) } else SoliDns.start(context, entry)
        android.widget.Toast.makeText(context, "DNS: $ip", android.widget.Toast.LENGTH_SHORT).show()
    }
    val gold = Color(0xFFF0B354)
    val neon = Color(0xFF46FF98)
    val shape = RoundedCornerShape(24.dp)

    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.85f).clip(shape).background(Color(0xFF14110D))
                .border(2.dp, Color(0xFF8A6A3A), shape).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(tr("اسکنر ریزالور", "Resolver scanner"), color = gold, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Text(
                tr("بهتر است VPN خاموش باشد. آی‌پی یا رنج /24 اضافه کنید (اختیاری).", "Best with VPN off. Add IPs or /24 ranges (optional)."),
                color = Color.White, fontSize = 12.sp,
            )
            OutlinedTextField(
                value = extra,
                onValueChange = { extra = it },
                modifier = Modifier.fillMaxWidth().heightIn(max = 110.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White),
            )
            TextButton(
                enabled = !running,
                onClick = {
                    running = true
                    results = emptyList()
                    scope.launch {
                        SoliResolverScan.scan(context, extra) { done, total, found ->
                            status = "$done / $total  •  ${found.size} ✔"
                            results = found
                        }
                        running = false
                        if (results.isEmpty()) status += "\n" + SoliResolverScan.why()
                    }
                },
            ) { Text(tr("⚡ شروع اسکن", "⚡ Start scan"), color = neon, fontSize = 16.sp) }
            Text(status, color = neon, fontSize = 13.sp)
            LazyColumn(Modifier.weight(1f)) {
                items(results, key = { it.first }) { (ip, ms) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(ip, color = Color.White, fontSize = 14.sp)
                        Text("$ms ms", color = neon, fontSize = 14.sp)
                        Text(
                            tr("استفاده DNS", "Use as DNS"), color = gold, fontSize = 13.sp,
                            modifier = Modifier.clickable { useAsDns(ip.substringBefore(' ')) },
                        )
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = {
                    val list = results.map { it.first.substringBefore(' ') }.ifEmpty { SoliResolverScan.saved(context) }
                    clipboard.setText(AnnotatedString(list.joinToString("\n")))
                }) { Text(tr("کپی سالم‌ها", "Copy working"), color = gold) }
                TextButton(onClick = onClose) { Text(tr("بستن", "Close"), color = gold) }
            }
        }
    }
}
