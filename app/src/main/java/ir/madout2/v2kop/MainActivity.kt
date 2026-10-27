package ir.madout2.v2kop

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.net.VpnService
import android.os.Bundle
import android.os.Process
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

val Navy = Color(0xFF070B1E)
val CardBg = Color(0xFF111936)
val Purple = Color(0xFF7C4DFF)
val PurpleLight = Color(0xFFB388FF)
val Muted = Color(0xFF8E9AC0)
val Green = Color(0xFF2ECC71)
val Red = Color(0xFFFF5252)

val S: Map<String, Pair<String, String>> = mapOf(
    "home" to ("خانه" to "Home"),
    "configs" to ("کانفیگ‌ها" to "Configs"),
    "stats" to ("آمار" to "Stats"),
    "settings" to ("تنظیمات" to "Settings"),
    "support" to ("پشتیبانی" to "Support"),
    "supported" to ("کانفیگ‌های پشتیبانی‌شده" to "Supported configs"),
    "website" to ("وب‌سایت" to "Website"),
    "connected" to ("متصل شد" to "Connected"),
    "connecting" to ("در حال اتصال..." to "Connecting..."),
    "disconnected" to ("متصل نیستید" to "Not connected"),
    "failed" to ("اتصال ناموفق بود" to "Connection failed"),
    "select_first" to ("ابتدا یک کانفیگ انتخاب کنید" to "Select a config first"),
    "vpn_denied" to ("مجوز VPN داده نشد" to "VPN permission denied"),
    "server" to ("سرور انتخاب‌شده" to "Selected server"),
    "no_server" to ("سروری انتخاب نشده" to "No server selected"),
    "download" to ("دانلود" to "Download"),
    "upload" to ("آپلود" to "Upload"),
    "total_dl" to ("کل دانلود" to "Total download"),
    "total_ul" to ("کل آپلود" to "Total upload"),
    "session" to ("مصرف این اتصال" to "This session"),
    "reset" to ("صفر کردن آمار" to "Reset stats"),
    "add" to ("افزودن" to "Add"),
    "import_clip" to ("وارد کردن از کلیپ‌بورد" to "Import from clipboard"),
    "ping_all" to ("تست پینگ همه" to "Test all pings"),
    "add_cfg" to ("افزودن کانفیگ" to "Add config"),
    "paste_hint" to ("لینک‌های vless:// vmess:// trojan:// ss:// را اینجا بچسبانید" to "Paste vless:// vmess:// trojan:// ss:// links here"),
    "cancel" to ("انصراف" to "Cancel"),
    "added" to ("کانفیگ اضافه شد:" to "Configs added:"),
    "invalid" to ("لینک معتبر پیدا نشد" to "No valid link found"),
    "empty" to ("هنوز کانفیگی اضافه نشده" to "No configs yet"),
    "timeout" to ("بدون پاسخ" to "Timeout"),
    "language" to ("زبان برنامه" to "App language"),
    "version" to ("نسخه" to "Version"),
    "sup_intro" to ("لینک کانفیگ باید با یکی از این پیشوندها شروع شود:" to "A config link must start with one of these prefixes:"),
    "sup_transport" to ("انواع انتقال (type):" to "Transports (type):"),
    "sup_security" to ("امنیت (security):" to "Security:"),
    "sup_tip" to ("می‌توانید چند لینک را با هم و هر کدام در یک خط وارد کنید." to "You can paste several links at once, one per line.")
)

fun tr(fa: Boolean, key: String): String {
    val p = S[key] ?: return key
    return if (fa) p.first else p.second
}

fun fmtBytes(b: Long): String {
    val kb = 1024.0
    val mb = kb * 1024
    val gb = mb * 1024
    return when {
        b >= gb -> String.format(Locale.US, "%.2f GB", b / gb)
        b >= mb -> String.format(Locale.US, "%.1f MB", b / mb)
        b >= kb -> String.format(Locale.US, "%.0f KB", b / kb)
        else -> "$b B"
    }
}

fun fmtSpeed(b: Long): String = fmtBytes(b) + "/s"

fun fmtTime(s: Long): String =
    String.format(Locale.US, "%02d:%02d:%02d", s / 3600, (s % 3600) / 60, s % 60)

fun startVpn(ctx: Context, link: String) {
    ctx.startService(
        Intent(ctx, V2VpnService::class.java).putExtra(V2VpnService.EXTRA_LINK, link)
    )
}

fun stopVpn(ctx: Context) {
    ctx.startService(
        Intent(ctx, V2VpnService::class.java).setAction(V2VpnService.ACTION_STOP)
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent { App() }
    }
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("v2kop", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    var fa by remember { mutableStateOf(prefs.getBoolean("fa", true)) }
    var cfgs by remember { mutableStateOf(loadCfgs(ctx)) }
    var selId by remember { mutableStateOf(prefs.getLong("sel", -1L)) }
    var tab by remember { mutableIntStateOf(0) }
    var sub by remember { mutableIntStateOf(0) }
    val pings = remember { mutableStateMapOf<Long, Int>() }

    LaunchedEffect(Unit) {
        Traffic.totalRx = prefs.getLong("trx", 0L)
        Traffic.totalTx = prefs.getLong("ttx", 0L)
    }

    LaunchedEffect(Unit) {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        while (true) {
            delay(2000)
            val active = cm.activeNetwork
            val caps = active?.let { cm.getNetworkCapabilities(it) }
            val vpnUp = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            if (!vpnUp && VpnState.conn == Conn.ON) {
                VpnState.conn = Conn.OFF
            }
        }
    }

    LaunchedEffect(VpnState.conn) {
        if (VpnState.conn == Conn.ON) {
            val uid = Process.myUid()
            var lastRx = maxOf(TrafficStats.getUidRxBytes(uid), 0L)
            var lastTx = maxOf(TrafficStats.getUidTxBytes(uid), 0L)
            val baseRx = lastRx
            val baseTx = lastTx
            Traffic.histDown.clear()
            Traffic.histUp.clear()
            while (true) {
                delay(1000)
                val r = maxOf(TrafficStats.getUidRxBytes(uid), 0L)
                val t = maxOf(TrafficStats.getUidTxBytes(uid), 0L)
                val dr = maxOf(r - lastRx, 0L)
                val dt = maxOf(t - lastTx, 0L)
                lastRx = r
                lastTx = t
                Traffic.downSpeed = dr
                Traffic.upSpeed = dt
                Traffic.sessionRx = maxOf(r - baseRx, 0L)
                Traffic.sessionTx = maxOf(t - baseTx, 0L)
                Traffic.sessionSec = (System.currentTimeMillis() - VpnState.startedAt) / 1000
                Traffic.totalRx += dr
                Traffic.totalTx += dt
                prefs.edit()
                    .putLong("trx", Traffic.totalRx)
                    .putLong("ttx", Traffic.totalTx)
                    .apply()
                Traffic.histDown.add(dr)
                Traffic.histUp.add(dt)
                if (Traffic.histDown.size > 60) {
                    Traffic.histDown.removeAt(0)
                    Traffic.histUp.removeAt(0)
                }
            }
        } else {
            Traffic.downSpeed = 0L
            Traffic.upSpeed = 0L
            Traffic.sessionSec = 0L
        }
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        val c = cfgs.firstOrNull { it.id == selId }
        if (res.resultCode == Activity.RESULT_OK && c != null) {
            startVpn(ctx, c.link)
        } else {
            Toast.makeText(ctx, tr(fa, "vpn_denied"), Toast.LENGTH_SHORT).show()
        }
    }

    val toggle: () -> Unit = {
        if (VpnState.conn == Conn.ON || VpnState.conn == Conn.CONNECTING) {
            stopVpn(ctx)
        } else {
            val sel = cfgs.firstOrNull { it.id == selId }
            if (sel == null) {
                Toast.makeText(ctx, tr(fa, "select_first"), Toast.LENGTH_SHORT).show()
                tab = 1
                sub = 0
            } else {
                val prep = VpnService.prepare(ctx)
                if (prep != null) launcher.launch(prep) else startVpn(ctx, sel.link)
            }
        }
    }

    BackHandler(enabled = tab == 3 && sub != 0) { sub = 0 }

    val scheme = darkColorScheme(
        primary = Purple,
        background = Navy,
        surface = CardBg,
        onSurface = Color.White,
        onBackground = Color.White
    )
    val navItems = listOf(
        Icons.Filled.Home to "home",
        Icons.Filled.Dns to "configs",
        Icons.Filled.BarChart to "stats",
        Icons.Filled.Settings to "settings"
    )

    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalLayoutDirection provides if (fa) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) {
            Scaffold(
                containerColor = Navy,
                bottomBar = {
                    NavigationBar(containerColor = CardBg) {
                        navItems.forEachIndexed { i, item ->
                            NavigationBarItem(
                                selected = tab == i,
                                onClick = {
                                    tab = i
                                    sub = 0
                                },
                                icon = { Icon(item.first, contentDescription = null) },
                                label = { Text(tr(fa, item.second), fontSize = 11.sp, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = Color.White,
                                    selectedTextColor = PurpleLight,
                                    indicatorColor = Purple,
                                    unselectedIconColor = Muted,
                                    unselectedTextColor = Muted
                                )
                            )
                        }
                    }
                }
            ) { pad ->
                Box(Modifier.padding(pad).fillMaxSize().background(Navy)) {
                    when (tab) {
                        0 -> HomeScreen(
                            fa = fa,
                            sel = cfgs.firstOrNull { it.id == selId },
                            onToggle = toggle,
                            onServer = {
                                tab = 1
                                sub = 0
                            }
                        )
                        1 -> ConfigsScreen(
                            fa = fa,
                            cfgs = cfgs,
                            selId = selId,
                            pings = pings,
                            onSelect = { id ->
                                selId = id
                                prefs.edit().putLong("sel", id).apply()
                            },
                            onDelete = { id ->
                                cfgs = cfgs.filter { it.id != id }
                                saveCfgs(ctx, cfgs)
                                pings.remove(id)
                                if (selId == id) {
                                    selId = -1L
                                    prefs.edit().putLong("sel", -1L).apply()
                                }
                            },
                            onAddText = { text ->
                                val found = text.split("\n", "\r", " ", "\t")
                                    .mapNotNull { parseLink(it) }
                                    .mapIndexed { i, c -> c.copy(id = System.nanoTime() + i) }
                                if (found.isNotEmpty()) {
                                    cfgs = cfgs + found
                                    saveCfgs(ctx, cfgs)
                                    if (selId == -1L) {
                                        selId = found[0].id
                                        prefs.edit().putLong("sel", selId).apply()
                                    }
                                }
                                found.size
                            },
                            onPingAll = {
                                pings.clear()
                                cfgs.forEach { c ->
                                    scope.launch { pings[c.id] = tcpPing(c.host, c.port) }
                                }
                            }
                        )
                        2 -> StatsScreen(fa) {
                            Traffic.totalRx = 0L
                            Traffic.totalTx = 0L
                            prefs.edit().putLong("trx", 0L).putLong("ttx", 0L).apply()
                        }
                        else -> {
                            when (sub) {
                                1 -> SupportScreen(fa) { sub = 0 }
                                2 -> SupportedScreen(fa) { sub = 0 }
                                else -> SettingsScreen(
                                    fa = fa,
                                    onLang = { v ->
                                        fa = v
                                        prefs.edit().putBoolean("fa", v).apply()
                                    },
                                    onSupport = { sub = 1 },
                                    onSupported = { sub = 2 }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        tint = Color.White
                    )
                }
            }
            Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        Spacer(Modifier.height(16.dp))
        content()
    }
}

@Composable
fun Stat(label: String, value: String, icon: ImageVector, modifier: Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = CardBg)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = PurpleLight)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(label, color = Muted, fontSize = 12.sp)
                Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
    }
}

@Composable
fun HomeScreen(fa: Boolean, sel: Cfg?, onToggle: () -> Unit, onServer: () -> Unit) {
    val conn = VpnState.conn
    val ring = when (conn) {
        Conn.ON -> Green
        Conn.CONNECTING -> PurpleLight
        Conn.ERROR -> Red
        Conn.OFF -> Purple
    }
    val grad = if (conn == Conn.ON) {
        listOf(Color(0xFF1FA463), Color(0xFF0B3D2A))
    } else {
        listOf(Purple, Color(0xFF1B2A6B))
    }
    val label = when (conn) {
        Conn.ON -> tr(fa, "connected")
        Conn.CONNECTING -> tr(fa, "connecting")
        Conn.ERROR -> tr(fa, "failed")
        Conn.OFF -> tr(fa, "disconnected")
    }
    val labelColor = when (conn) {
        Conn.ON -> Green
        Conn.CONNECTING -> PurpleLight
        Conn.ERROR -> Red
        Conn.OFF -> Muted
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("V2 KOP", fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, color = PurpleLight)
        Text("Fast • Secure • Free", color = Muted, fontSize = 13.sp)
        Spacer(Modifier.height(28.dp))
        Box(
            Modifier.size(160.dp).clip(CircleShape)
                .background(Brush.verticalGradient(grad))
                .border(4.dp, ring, CircleShape)
                .clickable { onToggle() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.PowerSettingsNew, contentDescription = null,
                tint = Color.White, modifier = Modifier.size(68.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(label, color = labelColor, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        if (conn == Conn.ERROR && VpnState.error.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(VpnState.error, color = Red, fontSize = 12.sp, textAlign = TextAlign.Center)
        }
        if (conn == Conn.ON) {
            Spacer(Modifier.height(4.dp))
            Text(
                fmtTime(Traffic.sessionSec),
                color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(22.dp))

        Card(
            onClick = onServer,
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = CardBg)
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Dns, contentDescription = null, tint = PurpleLight)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(tr(fa, "server"), color = Muted, fontSize = 12.sp)
                    Text(
                        sel?.name ?: tr(fa, "no_server"),
                        color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1
                    )
                    if (sel != null) Text(sel.proto, color = PurpleLight, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(tr(fa, "download"), fmtSpeed(Traffic.downSpeed), Icons.Filled.ArrowDownward, Modifier.weight(1f))
            Stat(tr(fa, "upload"), fmtSpeed(Traffic.upSpeed), Icons.Filled.ArrowUpward, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(tr(fa, "total_dl"), fmtBytes(Traffic.totalRx), Icons.Filled.ArrowDownward, Modifier.weight(1f))
            Stat(tr(fa, "total_ul"), fmtBytes(Traffic.totalTx), Icons.Filled.ArrowUpward, Modifier.weight(1f))
        }
    }
}

@Composable
fun ConfigsScreen(
    fa: Boolean,
    cfgs: List<Cfg>,
    selId: Long,
    pings: Map<Long, Int>,
    onSelect: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onAddText: (String) -> Int,
    onPingAll: () -> Unit
) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var show by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }

    fun report(n: Int) {
        val msg = if (n > 0) tr(fa, "added") + " " + n else tr(fa, "invalid")
        Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(tr(fa, "configs"), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { show = true },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Purple)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(tr(fa, "add"))
            }
            OutlinedButton(
                onClick = { report(onAddText(clip.getText()?.text ?: "")) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Filled.ContentPaste, contentDescription = null, tint = PurpleLight)
                Spacer(Modifier.width(6.dp))
                Text(tr(fa, "import_clip"), color = Color.White, fontSize = 12.sp, maxLines = 1)
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onPingAll, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Speed, contentDescription = null, tint = PurpleLight)
            Spacer(Modifier.width(6.dp))
            Text(tr(fa, "ping_all"), color = Color.White)
        }
        Spacer(Modifier.height(12.dp))

        if (cfgs.isEmpty()) {
            Text(tr(fa, "empty"), color = Muted)
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(cfgs, key = { it.id }) { c ->
                    val p = pings[c.id]
                    Card(
                        onClick = { onSelect(c.id) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = CardBg),
                        border = if (c.id == selId) BorderStroke(2.dp, Purple) else null
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(c.name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text("${c.proto} | ${c.host}:${c.port}", color = Muted, fontSize = 12.sp, maxLines = 1)
                                if (p != null) {
                                    Text(
                                        if (p < 0) tr(fa, "timeout") else "$p ms",
                                        color = if (p < 0) Red else Green,
                                        fontSize = 12.sp
                                    )
                                }
                            }
                            if (c.id == selId) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Purple)
                            }
                            IconButton(onClick = { onDelete(c.id) }) {
                                Icon(Icons.Filled.Delete, contentDescription = null, tint = Muted)
                            }
                        }
                    }
                }
            }
        }
    }

    if (show) {
        AlertDialog(
            onDismissRequest = { show = false },
            title = { Text(tr(fa, "add_cfg")) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    placeholder = { Text(tr(fa, "paste_hint"), fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth().height(160.dp)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    report(onAddText(text))
                    text = ""
                    show = false
                }) { Text(tr(fa, "add")) }
            },
            dismissButton = {
                TextButton(onClick = { show = false }) { Text(tr(fa, "cancel")) }
            },
            containerColor = CardBg,
            titleContentColor = Color.White,
            textContentColor = Color.White
        )
    }
}

@Composable
fun SpeedChart(values: List<Long>, color: Color, modifier: Modifier) {
    Canvas(modifier) {
        if (values.size < 2) return@Canvas
        val max = (values.maxOrNull() ?: 1L).coerceAtLeast(1024L).toFloat()
        val dx = size.width / (values.size - 1)
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = dx * i
            val y = size.height - (v / max) * size.height
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(width = 4f))
    }
}

@Composable
fun StatsScreen(fa: Boolean, onReset: () -> Unit) {
    Page(tr(fa, "stats")) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = CardBg)
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(tr(fa, "download"), color = Green, fontWeight = FontWeight.Bold)
                    Text(fmtSpeed(Traffic.downSpeed), color = Color.White, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                SpeedChart(Traffic.histDown.toList(), Green, Modifier.fillMaxWidth().height(90.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = CardBg)
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(tr(fa, "upload"), color = PurpleLight, fontWeight = FontWeight.Bold)
                    Text(fmtSpeed(Traffic.upSpeed), color = Color.White, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                SpeedChart(Traffic.histUp.toList(), PurpleLight, Modifier.fillMaxWidth().height(90.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(tr(fa, "total_dl"), fmtBytes(Traffic.totalRx), Icons.Filled.ArrowDownward, Modifier.weight(1f))
            Stat(tr(fa, "total_ul"), fmtBytes(Traffic.totalTx), Icons.Filled.ArrowUpward, Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = CardBg)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(tr(fa, "session"), color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    fmtBytes(Traffic.sessionRx) + "  /  " + fmtBytes(Traffic.sessionTx),
                    color = Color.White, fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(2.dp))
                Text(fmtTime(Traffic.sessionSec), color = PurpleLight)
            }
        }
        Spacer(Modifier.height(16.dp))
        OutlinedButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
            Text(tr(fa, "reset"), color = Color.White)
        }
    }
}

@Composable
fun NavRow(icon: ImageVector, title: String, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardBg)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = PurpleLight)
            Spacer(Modifier.width(14.dp))
            Text(title, color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun SettingsScreen(
    fa: Boolean,
    onLang: (Boolean) -> Unit,
    onSupport: () -> Unit,
    onSupported: () -> Unit
) {
    Page(tr(fa, "settings")) {
        Text(tr(fa, "language"), color = Muted)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = { onLang(true) },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = if (fa) Purple else CardBg)
            ) { Text("فارسی", color = Color.White) }
            Button(
                onClick = { onLang(false) },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = if (!fa) Purple else CardBg)
            ) { Text("English", color = Color.White) }
        }
        Spacer(Modifier.height(20.dp))
        NavRow(Icons.Filled.CheckCircle, tr(fa, "supported"), onSupported)
        Spacer(Modifier.height(12.dp))
        NavRow(Icons.Filled.Email, tr(fa, "support"), onSupport)
        Spacer(Modifier.height(20.dp))
        Text(tr(fa, "version") + ": 1.0.0", color = Muted)
    }
}

@Composable
fun LinkCard(icon: ImageVector, title: String, sub: String, url: String) {
    val uri = LocalUriHandler.current
    Card(
        onClick = { uri.openUri(url) },
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardBg)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = PurpleLight)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold)
                Text(sub, color = Muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
fun SupportScreen(fa: Boolean, onBack: () -> Unit) {
    Page(tr(fa, "support"), onBack) {
        LinkCard(Icons.Filled.Send, "Telegram", "@Dantal99", "https://t.me/Dantal99")
        Spacer(Modifier.height(12.dp))
        LinkCard(Icons.Filled.PhotoCamera, "Instagram", "@dani.madout2", "https://instagram.com/dani.madout2")
        Spacer(Modifier.height(12.dp))
        LinkCard(Icons.Filled.Public, tr(fa, "website"), "madout2.ir", "https://madout2.ir")
    }
}

@Composable
fun ProtoCard(prefix: String, name: String, desc: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardBg)
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(prefix, color = PurpleLight, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Text(name, color = Color.White, fontWeight = FontWeight.Bold)
            Text(desc, color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
fun SupportedScreen(fa: Boolean, onBack: () -> Unit) {
    Page(tr(fa, "supported"), onBack) {
        Text(tr(fa, "sup_intro"), color = Muted)
        Spacer(Modifier.height(12.dp))
        ProtoCard("vless://", "VLESS", "TLS · REALITY · XTLS Vision")
        Spacer(Modifier.height(10.dp))
        ProtoCard("vmess://", "VMess", "Base64 · TLS")
        Spacer(Modifier.height(10.dp))
        ProtoCard("trojan://", "Trojan", "TLS")
        Spacer(Modifier.height(10.dp))
        ProtoCard("ss://", "Shadowsocks", "method:password")
        Spacer(Modifier.height(18.dp))
        Text(tr(fa, "sup_transport"), color = Muted)
        Spacer(Modifier.height(6.dp))
        Text(
            "tcp · ws · grpc · httpupgrade · xhttp · h2 · kcp",
            color = Color.White, fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(14.dp))
        Text(tr(fa, "sup_security"), color = Muted)
        Spacer(Modifier.height(6.dp))
        Text("tls · reality · none", color = Color.White, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))
        Text(tr(fa, "sup_tip"), color = Muted, fontSize = 12.sp)
    }
}
