@file:OptIn(ExperimentalFoundationApi::class)
package app.ioslite

import android.content.*
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.WindowCompat
import kotlinx.coroutines.*
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent { Home() }
    }
}

data class App(val label: String, val pkg: String, val icon: ImageBitmap)

fun loadApps(c: Context): List<App> {
    val pm = c.packageManager
    val q = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return pm.queryIntentActivities(q, 0)
        .filter { it.activityInfo.packageName != c.packageName }
        .map { App(it.loadLabel(pm).toString(), it.activityInfo.packageName, it.loadIcon(pm).toBitmap(96, 96).asImageBitmap()) }
        .distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
}

fun pickDock(a: List<App>): List<App> {
    val d = listOf("dialer", "mms|messag|sms", "chrome|browser", "camera")
        .mapNotNull { k -> a.firstOrNull { Regex(k).containsMatchIn(it.pkg) } }
    return (d + a).distinctBy { it.pkg }.take(4)
}

// Glass look: translucent gradient + light border. Lite mode = flat tint (cheaper to draw).
fun Modifier.glass(lite: Boolean): Modifier {
    val s = RoundedCornerShape(30.dp)
    val fill: Brush = if (lite) SolidColor(Color(0x44FFFFFF)) else Brush.verticalGradient(listOf(Color(0x66FFFFFF), Color(0x22FFFFFF)))
    return clip(s).background(fill).border(1.dp, Color(0x55FFFFFF), s)
}

@Composable
fun Home() {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("p", 0) }
    var lite by remember { mutableStateOf(prefs.getBoolean("lite", false)) }
    var apps by remember { mutableStateOf(emptyList<App>()) }
    var searching by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { apps = withContext(Dispatchers.Default) { loadApps(ctx) } }
    val dock = remember(apps) { pickDock(apps) }
    val pages = remember(apps) { apps.filter { it !in dock }.chunked(24) }
    val pager = rememberPagerState { maxOf(pages.size, 1) }
    fun open(a: App) {
        ctx.packageManager.getLaunchIntentForPackage(a.pkg)?.let { ctx.startActivity(it) }
        searching = false; q = ""
    }

    Box(Modifier.fillMaxSize().background(Color(0x33000000))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Spacer(Modifier.height(56.dp))
            HorizontalPager(pager, Modifier.weight(1f)) { p ->
                LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize().padding(horizontal = 12.dp), userScrollEnabled = false) {
                    items(pages.getOrElse(p) { emptyList() }) { a -> AppIcon(a, true) { open(a) } }
                }
            }
            Row(Modifier.align(Alignment.CenterHorizontally).padding(6.dp)) {
                repeat(pager.pageCount) { i ->
                    Box(Modifier.padding(3.dp).size(7.dp).clip(CircleShape)
                        .background(Color.White.copy(alpha = if (i == pager.currentPage) 1f else 0.4f)))
                }
            }
            BasicText("Search",
                Modifier.align(Alignment.CenterHorizontally).glass(lite).clickable { searching = true }
                    .padding(horizontal = 28.dp, vertical = 8.dp),
                style = TextStyle(color = Color.White, fontSize = 13.sp))
            Row(Modifier.fillMaxWidth().padding(12.dp).glass(lite).padding(10.dp), Arrangement.SpaceEvenly) {
                dock.forEach { a -> AppIcon(a, false) { open(a) } }
            }
        }
        Island(lite) {
            lite = !lite
            prefs.edit().putBoolean("lite", lite).apply()
            Toast.makeText(ctx, if (lite) "Lite mode on" else "Glass mode on", Toast.LENGTH_SHORT).show()
        }
        if (searching) Column(Modifier.fillMaxSize().background(Color(0xEE000000)).statusBarsPadding().padding(16.dp)) {
            BasicTextField(q, { q = it }, Modifier.fillMaxWidth().glass(lite).padding(14.dp), singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 17.sp), cursorBrush = SolidColor(Color.White))
            LazyColumn(Modifier.padding(top = 12.dp)) {
                items(apps.filter { it.label.contains(q, true) }) { a ->
                    Row(Modifier.fillMaxWidth().clickable { open(a) }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Image(a.icon, null, Modifier.size(40.dp).clip(RoundedCornerShape(percent = 23)))
                        BasicText(a.label, Modifier.padding(start = 12.dp), style = TextStyle(color = Color.White, fontSize = 16.sp))
                    }
                }
            }
        }
    }
    BackHandler(searching) { searching = false }
}

@Composable
fun AppIcon(a: App, label: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Image(a.icon, a.label, Modifier.size(60.dp).clip(RoundedCornerShape(percent = 23)))
        if (label) BasicText(a.label, Modifier.padding(top = 4.dp),
            style = TextStyle(color = Color.White, fontSize = 11.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// Tap = expand/collapse. Long-press = toggle Lite mode.
@Composable
fun BoxScope.Island(lite: Boolean, onLong: () -> Unit) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var time by remember { mutableStateOf("") }
    var bat by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            bat = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra("level", 0) ?: 0
            delay(30_000)
        }
    }
    val spec: AnimationSpec<Dp> = if (lite) snap() else spring(0.6f, Spring.StiffnessMediumLow)
    val w by animateDpAsState(if (open) 330.dp else 120.dp, spec)
    val h by animateDpAsState(if (open) 84.dp else 34.dp, spec)
    Box(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 6.dp).size(w, h)
        .clip(RoundedCornerShape(if (open) 30.dp else 20.dp)).background(Color.Black)
        .combinedClickable(onClick = { open = !open }, onLongClick = onLong),
        contentAlignment = Alignment.Center) {
        if (open) Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            BasicText(time, style = TextStyle(color = Color.White, fontSize = 30.sp))
            BasicText("$bat%", style = TextStyle(color = Color(0xFF30D158), fontSize = 18.sp))
        }
    }
}
