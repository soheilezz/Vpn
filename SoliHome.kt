package com.mlmvpn.scanner.ui.home

import android.app.Activity
import android.net.VpnService
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mlmvpn.scanner.R
import com.mlmvpn.scanner.store.tr
import com.mlmvpn.scanner.ui.LocalSystemBottomPadding
import com.mlmvpn.scanner.ui.LocalSystemTopPadding
import com.mlmvpn.scanner.widget.WidgetConnect
import com.mlmvpn.scanner.widget.WidgetConnectService
import com.mlmvpn.scanner.widget.WidgetFormat
import com.mlmvpn.scanner.widget.WidgetLive
import com.mlmvpn.scanner.widget.WidgetMethods
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val DefaultNeon = Color(0xFF46FF98)
/** The accent the user picked; every live green on these screens follows it. */
private var Neon by mutableStateOf(DefaultNeon)
private val Gold = Color(0xFFF0B354)
private val Rust = Color(0xFF6B5033)
private const val ART_W = 841f
private const val ART_H = 1870f

/** The retro home screen; "All tools" opens SoliVPN's own grid. */
@Composable
fun HomeScreen(
    isRunning: Boolean,
    showTraffic: Boolean,
    trafficDown: Float,
    trafficUp: Float,
    onOpen: (HomeApp) -> Unit,
    onOpenUpdate: () -> Unit = {},
    onOpenSetting: (String) -> Unit = {},
) {
    val saved = LocalContext.current.getSharedPreferences("soli", android.content.Context.MODE_PRIVATE)
    LaunchedEffect(Unit) { Neon = Color(saved.getInt("accent", DefaultNeon.toArgb())) }
    var tools by rememberSaveable { mutableStateOf(false) }
    if (tools) {
        BackHandler { tools = false }
        AllTools(onOpen) { tools = false }
    } else {
        SoliHome(onOpen, onShowAll = { tools = true })
    }
}

@Composable
private fun AllTools(onOpen: (HomeApp) -> Unit, onBack: () -> Unit) {
    val apps = remember {
        (HomeDestinations.GRID_DEFAULT + HomeDestinations.DOCK)
            .distinctBy { it.id }
            .filterNot { it.id == "widgetstudio" || it.id == "store" || it.id == "windscribe" || it.id == com.mlmvpn.scanner.chat.MlmChat.TILE_ID }
    }
    val context = LocalContext.current
    var open by remember { mutableStateOf<String?>(null) }
    val close = { open = null }
    when (open) {
        "resolver" -> SoliResolverDialog(close)
        "proxy" -> SoliProxyDialog(close)
        "logs" -> SoliLogsDialog(onClose = close)
        "dns" -> SoliDnsDialog(close)
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF0B0907))) {
        Image(painterResource(R.drawable.soli_page), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Column(Modifier.fillMaxSize().padding(top = LocalSystemTopPadding.current, bottom = LocalSystemBottomPadding.current)) {
            Text(
                "\u2039  SoliVPN",
                color = Gold, fontSize = 24.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.clickable(onClick = onBack).padding(20.dp),
            )
            LazyVerticalGrid(GridCells.Fixed(3), Modifier.weight(1f).padding(horizontal = 12.dp)) {
                val extras = listOf(
                    Triple("dns", "🎮", tr("DNS بازی", "Game DNS")),
                    Triple("proxy", "✈️", tr("پروکسی تلگرام ۲", "Telegram Proxy 2")),
                    Triple("resolver", "📡", tr("ریزالور", "Resolver")),
                    Triple("logs", "🧾", tr("گزارش‌ها", "Logs")),
                )
                items(extras.size, key = { extras[it].first }) { i ->
                    val (id, icon, label) = extras[i]
                    Column(
                        Modifier
                            .padding(5.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xD914110D))
                            .border(1.5.dp, Neon, RoundedCornerShape(18.dp))
                            .clickable { open = id }
                            .padding(vertical = 14.dp, horizontal = 4.dp)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.size(54.dp), contentAlignment = Alignment.Center) { Text(icon, fontSize = 30.sp) }
                        Spacer(Modifier.height(8.dp))
                        Text(label, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                items(apps.size, key = { apps[it].id }) { i ->
                    val app = apps[i]
                    Column(
                        Modifier
                            .padding(5.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xD914110D))
                            .border(1.5.dp, Rust, RoundedCornerShape(18.dp))
                            .clickable { onOpen(app) }
                            .padding(vertical = 14.dp, horizontal = 4.dp)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AppIconTile(app = app, size = 54.dp)
                        Spacer(Modifier.height(8.dp))
                        Text(stringResource(app.labelRes), color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SoliHome(onOpen: (HomeApp) -> Unit, onShowAll: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { WidgetLive.attach(context) }
    DisposableEffect(Unit) {
        WidgetLive.wantCountry("soli", true)
        onDispose { WidgetLive.wantCountry("soli", false) }
    }
    val conn by WidgetLive.conn.collectAsState()
    val traffic by WidgetLive.traffic.collectAsStateWithLifecycle()

    // Only what this build really contains.
    val engines = remember {
        listOf(
            "game", "lantern", "proton", "outline", "openvpn", "npv", "warp", "nodes", "psiphon", "tor",
            "wireguard", "warp_on_warp", "masque", "geph", "amnezia", "windscribe", "urnetwork",
            "quick", "mae", "flux", "fenix", "github", "vpngate",
        ).mapNotNull { id ->
            HomeDestinations.gridById(id) ?: HomeDestinations.DOCK.firstOrNull { it.id == id }
        }
    }
    val prefs = remember { context.getSharedPreferences("soli", android.content.Context.MODE_PRIVATE) }
    var selectedId by remember { mutableStateOf(prefs.getString("selected", null) ?: "warp") }
    fun select(id: String) {
        selectedId = id
        prefs.edit().putString("selected", id).apply()
    }
    LaunchedEffect(conn.method, conn.up, conn.busy) {
        val method = conn.method
        if ((conn.up || conn.busy) && method != null && engines.any { it.id == method }) select(method)
    }
    var order by remember {
        val kept = prefs.getString("engine_order", "")!!.split(',').filter { it.isNotBlank() }
        val all = listOf("aether") + engines.map { it.id }
        mutableStateOf(kept.filter { it in all } + all.filterNot { it in kept })
    }
    fun move(id: String, to: Int) {
        val next = order.toMutableList()
        next.remove(id)
        next.add(to.coerceIn(0, next.size), id)
        order = next
        prefs.edit().putString("engine_order", next.joinToString(",")).apply()
    }
    var menuFor by remember { mutableStateOf<String?>(null) }
    val results by SoliSmart.results.collectAsState()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState(order.indexOf(selectedId).coerceAtLeast(0))
    val aether by SoliAether.state.collectAsState()
    val isAether = selectedId == "aether"
    val up = conn.up || aether.up
    val busy = !up && (conn.busy || aether.busy)
    val since = if (aether.up) aether.since else conn.since
    val rxRate = if (aether.up) aether.rxRate else traffic.rxRate.toLong()
    val txRate = if (aether.up) aether.txRate else traffic.txRate.toLong()
    var chooser by remember { mutableStateOf(false) }
    val smartRunning by SoliSmart.running.collectAsState()
    val smartNote by SoliSmart.note.collectAsState()
    val selected = engines.firstOrNull { it.id == selectedId } ?: engines.first()
    val active = engines.firstOrNull { it.id == conn.method }
    val isThis = conn.method == selected.id

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(up) {
        while (up) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            if (selectedId == "aether") SoliAether.start(context)
            else WidgetConnectService.start(context, selectedId, null)
        }
    }
    val smartConsent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) SoliSmart.start(context) { select(it) }
    }
    fun smart() {
        if (smartRunning) {
            SoliSmart.cancel(context)
            return
        }
        if (com.mlmvpn.scanner.data.ScanGuard.isScanBusy()) return
        scope.launch {
            val prep = withContext(Dispatchers.IO) { runCatching { VpnService.prepare(context) }.getOrNull() }
            if (prep != null) runCatching { smartConsent.launch(prep) } else SoliSmart.start(context) { select(it) }
        }
    }

    fun toggle() {
        // A manual tap ends any automatic search first.
        if (smartRunning) SoliSmart.cancel(context)
        if (isAether) {
            if (aether.up || aether.busy) {
                SoliAether.stop(context)
                return
            }
            if (conn.up || conn.busy) WidgetConnect.disconnect(context)
            scope.launch {
                // Let the other engine release the VPN before this one takes it.
                delay(800)
                val prep = withContext(Dispatchers.IO) { runCatching { VpnService.prepare(context) }.getOrNull() }
                if (prep != null) runCatching { consent.launch(prep) } else SoliAether.start(context)
            }
            return
        }
        if (conn.busy && isThis) {
            WidgetConnect.disconnect(context)
            return
        }
        if (!WidgetMethods.isMethod(selected.id)) {
            onOpen(selected)
            return
        }
        if (com.mlmvpn.scanner.data.ScanGuard.isScanBusy()) {
            android.widget.Toast.makeText(
                context,
                tr("یک اسکن در حال اجراست؛ اول آن را متوقف کنید", "A scan is running; stop it first"),
                android.widget.Toast.LENGTH_LONG,
            ).show()
            return
        }
        SoliAether.stop(context)
        scope.launch {
            val prep = withContext(Dispatchers.IO) { runCatching { VpnService.prepare(context) }.getOrNull() }
            if (prep != null) runCatching { consent.launch(prep) }
            else WidgetConnectService.start(context, selected.id, null)
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color(0xFF0B0907))
                .padding(top = LocalSystemTopPadding.current, bottom = LocalSystemBottomPadding.current),
            contentAlignment = Alignment.Center,
        ) {
            // Scaled to whichever side is tighter, so the page never scrolls.
            val w = if (maxWidth / maxHeight > ART_W / ART_H) maxHeight * (ART_W / ART_H) else maxWidth
            val u = w / ART_W
            val density = LocalContext.current.resources.displayMetrics.density
            fun text(px: Float): TextUnit = (u.value * px).sp
            fun Modifier.at(x: Int, y: Int, x2: Int, y2: Int) =
                this.offset(u * x, u * y).size(u * (x2 - x), u * (y2 - y))

            CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit.Density(density, fontScale = 1f),
            ) {
                Box(Modifier.size(w, u * ART_H)) {
                    Image(painterResource(R.drawable.soli_bg), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    Image(
                        painterResource(R.drawable.soli_avatar), null,
                        Modifier.at(10, 112, 218, 320).clip(CircleShape),
                        contentScale = ContentScale.Crop,
                    )
                    Box(Modifier.at(248, 195, 588, 292), contentAlignment = Alignment.Center) {
                        Text("SoliVPN", color = Gold, fontSize = text(62f), fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, maxLines = 1)
                    }

                    // Status and globe
                    Column(Modifier.at(66, 370, 438, 740), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            when {
                                smartNote != null -> smartNote!!
                                up -> tr("متصل", "Connected")
                                busy -> tr("در حال اتصال…", "Connecting…")
                                else -> tr("قطع", "Offline")
                            },
                            color = if (busy || smartNote != null) Gold else Neon, fontSize = text(if (smartNote != null) 26f else 38f), fontWeight = FontWeight.Bold,
                        )
                        Globe(up, Modifier.weight(1f).aspectRatio(1f).alpha(if (up) 1f else 0.45f))
                        Text(
                            if (up) WidgetFormat.clock(now - since) else "00:00",
                            color = Neon, fontSize = text(34f),
                        )
                    }

                    // Real traffic counters
                    Row(Modifier.at(75, 788, 435, 860), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceAround) {
                        Text("↓ " + if (up) WidgetFormat.rate(rxRate) else "—", color = Neon, fontSize = text(27f), maxLines = 1)
                        Text("↑ " + if (up) WidgetFormat.rate(txRate) else "—", color = Color.White, fontSize = text(27f), maxLines = 1)
                    }

                    Wave(up, Modifier.at(56, 892, 448, 1118).clip(RoundedCornerShape(u * 40)))

                    Column(Modifier.at(62, 1175, 444, 1328), verticalArrangement = Arrangement.SpaceEvenly) {
                        Line(tr("کشور خروج", "Exit country"), if (conn.up) conn.country?.let { WidgetFormat.flag(it) + " " + WidgetFormat.countryName(it) } ?: "…" else "—", text(26f))
                        Line(tr("روش فعال", "Active"), if (aether.up || aether.busy) "Aether " + (aether.note ?: "") else active?.let { stringResource(it.labelRes) } ?: aether.note ?: "—", text(26f))
                        Line(tr("مصرف", "Session"), if (aether.up) WidgetFormat.bytes(aether.rx + aether.tx) else if (conn.up) WidgetFormat.bytes(traffic.rx + traffic.tx) else "—", text(26f))
                    }

                    Box(Modifier.at(570, 328, 745, 370), contentAlignment = Alignment.Center) {
                        Text("VPN ENGINES", color = Gold, fontSize = text(22f), fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    // Only this list scrolls, inside its frame. Long-press a row to move it.
                    LazyColumn(Modifier.at(516, 408, 780, 1322), state = listState, verticalArrangement = Arrangement.spacedBy(u * 12)) {
                        items(order, key = { it }) { id ->
                            val app = engines.firstOrNull { it.id == id }
                            if (app == null && id != "aether") return@items
                            val sel = selectedId == id
                            val shape = RoundedCornerShape(u * 22)
                            Box {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(u * 112)
                                        .clip(shape)
                                        .background(Brush.verticalGradient(if (sel) listOf(lerp(Neon, Color.Black, 0.65f), lerp(Neon, Color.Black, 0.9f)) else listOf(Color(0xFF2A241C), Color(0xFF0E0C09))))
                                        .border(u * 3, if (sel) Neon else Rust, shape)
                                        .combinedClickable(onClick = { select(id) }, onLongClick = { menuFor = id })
                                        .padding(horizontal = u * 14),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (app == null) AetherBadge(u * 76, text(44f))
                                    else AppIconTile(app = app, size = u * 76, connected = conn.up && conn.method == id)
                                    Spacer(Modifier.width(u * 14))
                                    Column {
                                        Text(if (app == null) "Aether" else stringResource(app.labelRes), color = Color.White, fontSize = text(25f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        results[id]?.let { r ->
                                            Text(r, color = if (r.startsWith("✔")) Neon else Color(0xFFFF6B6B), fontSize = text(22f), maxLines = 1)
                                        }
                                    }
                                }
                                androidx.compose.material3.DropdownMenu(expanded = menuFor == id, onDismissRequest = { menuFor = null }) {
                                    listOf(
                                        tr("⤒ ببر بالای لیست", "Move to top") to 0,
                                        tr("↑ یکی بالا", "Move up") to order.indexOf(id) - 1,
                                        tr("↓ یکی پایین", "Move down") to order.indexOf(id) + 1,
                                    ).forEach { (label, to) ->
                                        androidx.compose.material3.DropdownMenuItem(
                                            text = { Text(label) },
                                            onClick = { move(id, to); menuFor = null },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    // The frame's handle, drawn live so it follows the list.
                    val info = listState.layoutInfo
                    val hidden = (info.totalItemsCount - info.visibleItemsInfo.size).coerceAtLeast(1)
                    val part = when {
                        !listState.canScrollBackward -> 0f
                        !listState.canScrollForward -> 1f
                        else -> (listState.firstVisibleItemIndex.toFloat() / hidden).coerceIn(0f, 1f)
                    }
                    Box(
                        Modifier.offset(u * 793, u * (422 + part * 420)).size(u * 9, u * 120)
                            .clip(CircleShape).background(Neon),
                    )

                    // Selected engine: connect, or open its own real settings page
                    Column(Modifier.at(72, 1402, 790, 1678), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isAether) AetherBadge(u * 92, text(54f)) else AppIconTile(app = selected, size = u * 92)
                            Spacer(Modifier.width(u * 22))
                            Text(if (isAether) "Aether" else stringResource(selected.labelRes), color = Color.White, fontSize = text(36f), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            RetroButton(
                                if (smartRunning) tr("لغو", "Cancel") else tr("✨ هوشمند", "✨ Smart"),
                                Gold, text(28f), Modifier.width(u * 230).height(u * 76),
                            ) { smart() }
                        }
                        RetroButton(tr("تنظیمات این موتور", "Engine settings"), Rust, text(30f), Modifier.fillMaxWidth().height(u * 70)) { if (isAether) chooser = true else onOpen(selected) }
                        RetroButton(
                            when {
                                isAether && (aether.up || aether.busy) -> tr("قطع اتصال", "Disconnect")
                                isAether -> tr("⚡ اتصال", "⚡ Connect")
                                conn.busy && isThis -> tr("قطع اتصال", "Disconnect")
                                WidgetMethods.isMethod(selected.id) -> tr("⚡ اتصال", "⚡ Connect")
                                else -> tr("باز کردن", "Open")
                            },
                            Neon, text(34f), Modifier.fillMaxWidth().height(u * 84),
                        ) { toggle() }
                    }

                    // Bottom bar
                    fun dock(id: String) = HomeDestinations.gridById(id) ?: HomeDestinations.DOCK.firstOrNull { it.id == id }
                    Nav(tr("همه ابزارها", "All tools"), Modifier.at(40, 1735, 222, 1835), text(27f), onShowAll)
                    Nav(tr("سرورها", "Servers"), Modifier.at(237, 1735, 418, 1835), text(27f)) { dock("nodes")?.let(onOpen) }
                    Nav(tr("مصرف", "Stats"), Modifier.at(428, 1735, 608, 1835), text(27f)) { dock("usage")?.let(onOpen) }
                    Nav(tr("تنظیمات", "Settings"), Modifier.at(620, 1735, 800, 1835), text(27f)) { dock("settings")?.let(onOpen) }
                    if (chooser) AetherChooser { chooser = false }
                }
            }
        }
    }
}

@Composable
private fun AetherBadge(size: Dp, letter: TextUnit) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.26f)).background(Brush.linearGradient(listOf(Color(0xFF7C5CFF), Color(0xFF14B8A6)))),
        contentAlignment = Alignment.Center,
    ) {
        Text("Æ", color = Color.White, fontSize = letter, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun AetherChooser(onClose: () -> Unit) {
    val context = LocalContext.current
    val current = remember { SoliAether.protocol(context) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF14110D))
                .border(2.dp, Rust, RoundedCornerShape(24.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(tr("پروتکل Aether", "Aether protocol"), color = Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            SoliAether.protocols.forEach { p ->
                RetroButton(p.uppercase(), if (p == current) Neon else Rust, 15.sp, Modifier.fillMaxWidth().height(46.dp)) {
                    SoliAether.setProtocol(context, p)
                    onClose()
                }
            }
            Text(tr("از اتصال بعدی اعمال می‌شود", "Applies on the next connect"), color = Color.White, fontSize = 12.sp)
        }
    }
}

/** Settings > Display: the accent colour. */
@Composable
fun SoliColourRow() {
    var choosing by remember { mutableStateOf(false) }
    if (choosing) AccentChooser { choosing = false }
    SoliSettingsLine("🎨", tr("رنگ برنامه", "App colour")) { choosing = true }
}

/** Settings > About: saved crash reports, opened in Logs. */
@Composable
fun SoliCrashRow() {
    var showing by remember { mutableStateOf(false) }
    if (showing) SoliLogsDialog(startWithCrashes = true) { showing = false }
    SoliSettingsLine("🧾", tr("گزارش کرش‌ها", "Crash logs")) { showing = true }
}

@Composable
private fun SoliSettingsLine(icon: String, title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(icon, fontSize = 22.sp)
        Spacer(Modifier.width(14.dp))
        Text(title, color = Color.White, fontSize = 16.sp, modifier = Modifier.weight(1f))
        Text("›", color = Gold, fontSize = 22.sp)
    }
}

@Composable
private fun AccentChooser(onClose: () -> Unit) {
    val context = LocalContext.current
    val colors = listOf(DefaultNeon, Color(0xFF38E1FF), Color(0xFF4F8CFF), Color(0xFFB57BFF), Color(0xFFFF5FA2), Color(0xFFFF6B4A), Color(0xFFFFC233), Color(0xFFF2F2F2))
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.clip(RoundedCornerShape(24.dp)).background(Color(0xFF14110D)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(tr("رنگ برنامه", "Accent colour"), color = Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            colors.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { c ->
                        Box(
                            Modifier.size(52.dp).clip(CircleShape).background(c)
                                .border(3.dp, if (c == Neon) Color.White else Color.Transparent, CircleShape)
                                .clickable {
                                    Neon = c
                                    context.getSharedPreferences("soli", android.content.Context.MODE_PRIVATE).edit().putInt("accent", c.toArgb()).apply()
                                    onClose()
                                },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Line(label: String, value: String, size: TextUnit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = Gold, fontSize = size, maxLines = 1)
        Text(value, color = Color.White, fontSize = size, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun RetroButton(label: String, edge: Color, size: TextUnit, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .clip(shape)
            .background(Brush.verticalGradient(listOf(edge.copy(alpha = 0.45f), Color(0xFF07190F))))
            .border(1.5.dp, edge, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontSize = size, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun Nav(label: String, modifier: Modifier, size: TextUnit, onClick: () -> Unit) {
    Box(modifier.clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, color = Color(0xFFD9B77E), fontSize = size, textAlign = TextAlign.Center, maxLines = 1)
    }
}

@Composable
private fun Globe(live: Boolean, modifier: Modifier) {
    var turn by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(live) {
        var last = 0L
        val period = if (live) 4_000_000_000.0 else 14_000_000_000.0
        while (true) withFrameNanos {
            if (last != 0L) turn = ((turn + (it - last) / period) % 1.0).toFloat()
            last = it
        }
    }
    Canvas(modifier) {
        val r = size.minDimension * 0.42f
        val line = Stroke(size.minDimension * 0.012f)
        drawCircle(lerp(Neon, Color.Black, 0.65f), r)
        drawCircle(Neon, r, style = line)
        // Meridians sweeping across the face read as the globe turning.
        for (i in 0 until 6) {
            val angle = (turn + i / 6f) * (2f * Math.PI.toFloat())
            if (kotlin.math.cos(angle) < 0f) continue
            val x = r * kotlin.math.sin(angle)
            val half = kotlin.math.abs(x)
            drawArc(
                Neon.copy(alpha = 0.75f), if (x >= 0f) -90f else 90f, 180f, false,
                Offset(center.x - half, center.y - r), Size(2 * half, 2 * r), style = line,
            )
        }
        for (k in listOf(-0.5f, 0f, 0.5f)) {
            val half = r * kotlin.math.sqrt(1f - k * k)
            drawLine(Neon.copy(alpha = 0.6f), Offset(center.x - half, center.y + r * k), Offset(center.x + half, center.y + r * k), line.width)
        }
        drawOval(Neon, Offset(center.x - r * 1.18f, center.y - r * 0.35f), Size(2.36f * r, 0.7f * r), style = line)
    }
}

/** The radio wave: dim while offline, scrolling while connected. */
@Composable
private fun Wave(live: Boolean, modifier: Modifier) {
    val image = androidx.compose.ui.graphics.ImageBitmap.imageResource(R.drawable.soli_wave)
    var shift by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(live) {
        while (live) withFrameNanos { shift = (it / 3_000_000_000.0 % 1.0).toFloat() }
    }
    val tint = if (Neon == DefaultNeon) null else androidx.compose.ui.graphics.ColorFilter.tint(Neon, androidx.compose.ui.graphics.BlendMode.Color)
    Canvas(modifier.alpha(if (live) 1f else 0.4f)) {
        val tile = size.height * image.width / image.height
        var x = -shift * tile
        while (x < size.width) {
            translate(left = x) {
                drawImage(image, dstSize = IntSize(tile.toInt() + 1, size.height.toInt()), colorFilter = tint)
            }
            x += tile
        }
    }
}

/** Settings > About, keeping the credit the GPL asks for. */
@Composable
fun SoliAbout(onBack: () -> Unit, backLabel: String, onOpenChangelog: () -> Unit) {
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    com.mlmvpn.scanner.ui.settings.IosScreen(title = "SoliVPN", onBack = onBack, backLabel = backLabel) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.soli_avatar), null, Modifier.size(150.dp).clip(CircleShape))
            Spacer(Modifier.height(16.dp))
            Text("SoliVPN 1.0", color = Gold, fontSize = 26.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(20.dp))
            Text(
                "Based on MLMVPN by mlmvpn (GPL-3.0). Aether engine by CluvexStudio and najishab (AGPL-3.0).",
                color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "MLMVPN source and license", color = Neon, fontSize = 15.sp,
                modifier = Modifier.clickable { uri.openUri("https://github.com/mlmvpn/mlmvpn_android") }.padding(12.dp),
            )
            Text(
                "Aether source and license", color = Neon, fontSize = 15.sp,
                modifier = Modifier.clickable { uri.openUri("https://github.com/najishab/Aether") }.padding(12.dp),
            )
        }
    }
}
