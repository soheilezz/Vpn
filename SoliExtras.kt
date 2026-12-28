package com.mlmvpn.scanner.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mlmvpn.scanner.store.tr
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.*

private val Gold = Color(0xFFF0B354)
private val Neon = Color(0xFF46FF98)

@Composable
private fun Frame(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.85f).clip(shape).background(Color(0xFF14110D))
                .border(2.dp, Color(0xFF8A6A3A), shape).padding(14.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(title, color = Gold, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = onClose) { Text("✕", color = Gold, fontSize = 18.sp) }
            }
            content()
        }
    }
}

/** This app's own log lines; Android lets an app read those without any permission. */
private fun readLog(): List<String> = runCatching {
    val process = ProcessBuilder("logcat", "-d", "-v", "time", "-t", "600", "--pid=" + android.os.Process.myPid()).start()
    process.inputStream.bufferedReader().readLines()
}.getOrDefault(emptyList())

private fun crashFiles(c: Context) =
    java.io.File(c.filesDir, "crashlogs").listFiles { f -> f.isFile && f.name.endsWith(".txt") }?.sortedByDescending { it.lastModified() }.orEmpty()

/** Writes into the public Downloads folder, so the file can be attached anywhere. */
private fun saveFile(c: Context, text: String) {
    val ok = android.os.Build.VERSION.SDK_INT >= 29 && runCatching {
        val values = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Downloads.DISPLAY_NAME, "SoliVPN-log-" + System.currentTimeMillis() + ".txt")
            put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/plain")
        }
        val uri = c.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
        c.contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray()) }
    }.isSuccess
    android.widget.Toast.makeText(c, if (ok) tr("در Downloads ذخیره شد", "Saved to Downloads") else tr("ذخیره نشد", "Could not save"), android.widget.Toast.LENGTH_SHORT).show()
}

private fun lineColor(line: String): Color {
    val l = line.lowercase()
    return when {
        " e/" in l || "error" in l || "failed" in l || "exception" in l || "fatal" in l || "working=false" in l || "no usable" in l -> Color(0xFFFF6B6B)
        "working=true" in l || "connected" in l && "disconnected" !in l && "not connected" !in l || "success" in l || "established" in l -> Neon
        else -> Color(0xFFD8D8D8)
    }
}

@Composable
fun SoliLogsDialog(startWithCrashes: Boolean = false, onClose: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val list = rememberLazyListState()
    var crashes by remember { mutableStateOf(startWithCrashes) }
    var lines by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(crashes) {
        lines = emptyList()
        while (true) {
            val fresh = withContext(Dispatchers.IO) {
                if (crashes) crashFiles(context).take(5).flatMap { listOf("========== " + it.name) + it.readLines() }
                else readLog() + SoliAether.logText().lines().filter { it.isNotBlank() }.map { "Aether  $it" }
            }
            val atEnd = !list.canScrollForward
            lines = fresh
            if (atEnd && !crashes && fresh.isNotEmpty()) list.scrollToItem(fresh.lastIndex)
            delay(2_000)
        }
    }
    // Very long logs do not fit through the share sheet, so only one end is sent.
    fun text() = lines.joinToString("\n").let { if (crashes) it.take(60_000) else it.takeLast(60_000) }
    Frame(tr("گزارش‌ها", "Logs") + "  ${lines.size}", onClose) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
            TextButton(onClick = { crashes = false }) { Text(tr("زنده", "Live"), color = if (!crashes) Neon else Color.Gray) }
            TextButton(onClick = { crashes = true }) { Text(tr("کرش‌ها", "Crashes") + " (${crashFiles(context).size})", color = if (crashes) Neon else Color.Gray) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { clipboard.setText(AnnotatedString(text())) }) { Text("📋", fontSize = 20.sp) }
            TextButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text())
                context.startActivity(Intent.createChooser(send, null))
            }) { Text("📤", fontSize = 20.sp) }
            TextButton(onClick = { saveFile(context, lines.joinToString("\n")) }) { Text("💾", fontSize = 20.sp) }
            TextButton(onClick = {
                if (crashes) crashFiles(context).forEach { it.delete() }
                else runCatching { ProcessBuilder("logcat", "-c").start() }
                lines = emptyList()
            }) { Text("🗑", fontSize = 20.sp) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().background(Color.Black).padding(6.dp), state = list) {
            items(lines) { line ->
                Text(line, color = lineColor(line), fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

/** Public Telegram proxies published by github.com/0xRadikal/Free-Telegram-Proxy. */
private fun fetchProxies(c: Context): List<String> {
    val urls = listOf(
        "https://raw.githubusercontent.com/0xRadikal/Free-Telegram-Proxy/main/top100.txt",
        "https://cdn.jsdelivr.net/gh/0xRadikal/Free-Telegram-Proxy@main/top100.txt",
    )
    for (url in urls) {
        val found = runCatching {
            val http = URL(url).openConnection() as HttpURLConnection
            http.connectTimeout = 8_000
            http.readTimeout = 8_000
            http.inputStream.bufferedReader().useLines { all ->
                all.map { it.trim() }.filter { it.startsWith("tg://proxy?") }.take(100).toList()
            }
        }.getOrDefault(emptyList())
        if (found.isNotEmpty()) {
            c.getSharedPreferences("soli", Context.MODE_PRIVATE).edit().putString("tg_proxies", found.joinToString("\n")).apply()
            return found
        }
    }
    return emptyList()
}

/** Time to open a TCP connection to the proxy, or -1. It does not prove the proxy itself works. */
private fun reach(link: String): Long = runCatching {
    val uri = Uri.parse(link)
    val start = System.nanoTime()
    java.net.Socket().use {
        it.connect(java.net.InetSocketAddress(uri.getQueryParameter("server")!!, uri.getQueryParameter("port")!!.toInt()), 3000)
    }
    (System.nanoTime() - start) / 1_000_000
}.getOrDefault(-1L)

@Composable
fun SoliProxyDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var links by remember {
        mutableStateOf(
            context.getSharedPreferences("soli", Context.MODE_PRIVATE).getString("tg_proxies", "")!!.lines().filter { it.isNotBlank() },
        )
    }
    var note by remember { mutableStateOf("") }
    fun update() {
        note = tr("در حال دریافت…", "Loading…")
        scope.launch {
            val fresh = withContext(Dispatchers.IO) { fetchProxies(context) }
            if (fresh.isNotEmpty()) links = fresh
            note = if (fresh.isEmpty()) tr("دریافت نشد؛ یک بار با VPN امتحان کنید", "Could not load; try once with the VPN on") else ""
        }
    }
    var pings by remember { mutableStateOf(emptyMap<String, Long>()) }
    var pinging by remember { mutableStateOf(false) }
    fun ping() {
        pinging = true
        pings = emptyMap()
        scope.launch {
            val gate = kotlinx.coroutines.sync.Semaphore(16)
            links.map { link ->
                launch {
                    gate.acquire()
                    val ms = withContext(Dispatchers.IO) { reach(link) }
                    gate.release()
                    pings = pings + (link to ms)
                }
            }.joinAll()
            // Fastest first; the ones that did not answer go to the bottom.
            links = links.sortedBy { pings[it]?.takeIf { ms -> ms >= 0 } ?: Long.MAX_VALUE }
            pinging = false
        }
    }
    LaunchedEffect(Unit) { update() }
    Frame(tr("پروکسی تلگرام ۲", "Telegram Proxy 2"), onClose) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("${links.size}  $note", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
            TextButton(enabled = !pinging, onClick = { ping() }) { Text(tr("⚡ پینگ", "⚡ Ping"), color = Gold) }
            TextButton(onClick = { update() }) { Text(tr("⟳ به‌روزرسانی", "⟳ Update"), color = Neon) }
        }
        Text(
            tr("پروکسی‌های عمومی دیگران‌اند؛ فهرست از 0xRadikal", "Public third-party proxies; list by 0xRadikal"),
            color = Color.Gray, fontSize = 11.sp,
        )
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(links) { link ->
                val uri = Uri.parse(link)
                Column(
                    Modifier.fillMaxWidth().border(1.dp, Color(0xFF6B5033), RoundedCornerShape(14.dp)).padding(10.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${uri.getQueryParameter("server")}:${uri.getQueryParameter("port")}", color = Color.White, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        pings[link]?.let { ms ->
                            Text(if (ms >= 0) "$ms ms" else "✗", color = if (ms >= 0) Neon else Color(0xFFFF6B6B), fontSize = 13.sp)
                        }
                    }
                    Row {
                        TextButton(onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                .onFailure { android.widget.Toast.makeText(context, tr("تلگرام پیدا نشد", "Telegram not found"), android.widget.Toast.LENGTH_SHORT).show() }
                        }) { Text(tr("باز کردن در تلگرام", "Open in Telegram"), color = Neon) }
                        TextButton(onClick = { clipboard.setText(AnnotatedString(link)) }) { Text(tr("کپی", "Copy"), color = Gold) }
                    }
                }
            }
        }
    }
}
