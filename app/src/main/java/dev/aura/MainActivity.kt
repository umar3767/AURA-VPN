package dev.aura

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*

private val mint = Color(0xFF77F4D9)
private val blue = Color(0xFF91ADFF)
private val dim = Color(0xFFABB6CB)
private val night = Color(0xFF090C14)
private val panel = Color(0xFF161D2B)

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private var route by mutableStateOf("all")
    private var options by mutableStateOf(emptyList<String>())
    private var pending by mutableStateOf(false)
    private var problem by mutableStateOf("")
    private val consent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) start() else fail("Нет разрешения на VPN")
    }
    private val notify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { prepareVpn() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        route = prefs.getString("route", "all") ?: "all"
        pending = savedInstanceState?.getBoolean("pending") == true
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = mint, background = night,
                surface = panel, onPrimary = night, onSurface = Color.White)) {
                val status by TunnelService.status.collectAsState()
                var sheet by rememberSaveable { mutableStateOf("") }
                val enabled = !pending && !status.running
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    Dashboard(status, route, problem, pending,
                        settings = { sheet = "settings" },
                        toggle = {
                            when {
                                status.running -> startService(Intent(this, TunnelService::class.java)
                                    .setAction(TunnelService.STOP))
                                !prefs.getBoolean("warned", false) -> sheet = "warning"
                                else -> request()
                            }
                        })
                }
                when (sheet) {
                    "warning" -> AlertDialog(onDismissRequest = { sheet = "" },
                        title = { Text("Публичная сеть VPN Gate") },
                        text = { Text("Серверами управляют добровольцы. Они могут вести журналы и видеть незашифрованные данные. Используйте HTTPS. DNS через Quad9. При разрыве связь может пойти напрямую. Скорость и доступ к TikTok не гарантированы.") },
                        confirmButton = { TextButton(onClick = {
                            prefs.edit().putBoolean("warned", true).apply()
                            sheet = ""
                            request()
                        }) { Text("Понимаю, продолжить") } },
                        dismissButton = { TextButton(onClick = { sheet = "" }) { Text("Отмена") } })
                    "settings" -> AlertDialog(onDismissRequest = { sheet = "" },
                        title = { Text("Маршрутизация") },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                if (!enabled) Text("Чтобы изменить режим, отключите VPN.", color = mint)
                                for (id in listOf("all") + options) {
                                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(enabled = enabled) {
                                        route = id
                                        prefs.edit().putString("route", id).apply()
                                        problem = ""
                                    }, verticalAlignment = Alignment.CenterVertically) {
                                        RadioButton(route == id, null, enabled = enabled)
                                        Spacer(Modifier.width(12.dp))
                                        Column {
                                            Text(if (id == "all") "Всё устройство" else "Только TikTok")
                                            if (id != "all") Text(id, fontSize = 12.sp, color = dim)
                                        }
                                    }
                                }
                                if (options.isEmpty()) Text("Поддерживаемый TikTok не найден", color = dim)
                                Spacer(Modifier.height(16.dp))
                                Text("Автоподбор и повторные попытки включены. IPv4 и DNS Quad9 идут через туннель, IPv6 блокируется для выбранного режима. При переподключении возможен прямой трафик.", color = dim)
                                TextButton(onClick = { sheet = "license" }) { Text("Исходники и лицензии") }
                            }
                        }, confirmButton = { TextButton(onClick = { sheet = "" }) { Text("Готово") } })
                    "license" -> AlertDialog(onDismissRequest = { sheet = "" },
                        title = { Text("AURA VPN · GPLv2") },
                        text = {
                            val notices = remember { assets.open("NOTICE.txt").bufferedReader().use { it.readText() } }
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                Text("github.com/umar3767/AURA-VPN\nOpenVPN for Android 0.7.69\n", color = mint)
                                Text(notices, fontSize = 12.sp, lineHeight = 16.sp)
                            }
                        }, confirmButton = { TextButton(onClick = { sheet = "settings" }) { Text("Назад") } })
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        options = packages.filter(::installed)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("pending", pending)
        super.onSaveInstanceState(outState)
    }

    private fun fail(text: String) {
        pending = false
        problem = text
    }

    private fun request() {
        problem = ""
        if (runCatching { routeTarget(route, ::installed) }.isFailure) {
            fail("Выбранный TikTok недоступен. Измените режим.")
            return
        }
        pending = true
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) notify.launch(Manifest.permission.POST_NOTIFICATIONS)
        else prepareVpn()
    }

    private fun prepareVpn() {
        runCatching {
            val dialog = VpnService.prepare(this)
            if (dialog == null) start() else consent.launch(dialog)
        }.onFailure { fail("VPN запрещён в настройках устройства") }
    }

    private fun start() {
        pending = false
        runCatching {
            startForegroundService(Intent(this, TunnelService::class.java)
                .setAction(TunnelService.START).putExtra("route", route))
        }.onFailure { fail("Не удалось запустить службу VPN") }
    }
}

@Composable
private fun Dashboard(status: Status, route: String, problem: String, pending: Boolean,
                      settings: () -> Unit, toggle: () -> Unit) {
    val online = status.phase == Phase.ONLINE
    val busy = status.running && !online
    val accent = if (online) mint else blue
    val action = when {
        online -> "Отключить"
        busy -> "Отменить"
        else -> "Подключить"
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF101829), night, night)))
        .safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.aura), null, Modifier.size(30.dp))
                Spacer(Modifier.width(10.dp))
                Text("AURA", fontSize = 20.sp, letterSpacing = 5.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = settings) { Text("Настройки", color = dim) }
            }
            Spacer(Modifier.height(24.dp))
            Text(status.phase.title, fontWeight = FontWeight.SemiBold, fontSize = 27.sp,
                textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            Text(problem.ifBlank { status.detail.ifBlank { "Автоподбор сервера" } },
                color = if (problem.isNotBlank() || status.phase == Phase.ERROR) Color(0xFFFFAD9A) else dim,
                textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp))
            Box(Modifier.size(242.dp).background(Brush.radialGradient(
                listOf(accent.copy(alpha = .30f), Color.Transparent))), contentAlignment = Alignment.Center) {
                if (busy) CircularProgressIndicator(Modifier.size(208.dp), color = mint, strokeWidth = 2.dp)
                Box(Modifier.size(189.dp).border(1.dp, accent.copy(.6f), CircleShape)
                    .padding(9.dp).background(Brush.linearGradient(listOf(accent, mint)), CircleShape)
                    .clickable(role = Role.Button, enabled = !pending, onClick = toggle),
                    contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Canvas(Modifier.size(46.dp)) {
                            val w = size.width
                            drawArc(night, -52f, 284f, false, Offset(w*.1f, w*.14f), Size(w*.8f,w*.8f),
                                style = Stroke(w*.075f, cap = StrokeCap.Round))
                            drawLine(night, Offset(w/2, w*.04f), Offset(w/2,w*.48f), w*.075f, StrokeCap.Round)
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(action, color = night, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(24.dp)).padding(20.dp)) {
                Text("СЕРВЕР  /  VPN GATE", fontSize = 11.sp, letterSpacing = 2.sp, color = accent)
                Text(status.server.ifBlank { "Автоматически" }, modifier = Modifier.padding(vertical = 8.dp))
                HorizontalDivider(color = Color.White.copy(.09f))
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = settings),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(if (route == "all") "Всё устройство" else "Только TikTok", Modifier.weight(1f))
                    Text("Изменить  ›", color = mint, fontSize = 14.sp)
                }
            }
            Text("Публичные серверы могут вести журналы.\nИспользуйте HTTPS.", color = dim, fontSize = 13.sp,
                lineHeight = 19.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 24.dp))
        }
    }
}
