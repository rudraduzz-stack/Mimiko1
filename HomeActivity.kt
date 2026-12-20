package com.mimiko.app

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale

private val accentS = mutableStateOf(Color(0xFFFF6FA5))
private val bg1S = mutableStateOf(Color(0xFF1A0B18))
private val bg2S = mutableStateOf(Color(0xFF3A1030))
private val cardS = mutableStateOf(Color(0xFF2B1226))
private val uiEn = mutableStateOf(false)

private fun L(hi: String, en: String): String = if (uiEn.value) en else hi
private fun f2(x: Float): String = String.format(Locale.US, "%.2f", x)

class HomeActivity : ComponentActivity() {
    private lateinit var p: Prefs
    private var tts: TextToSpeech? = null

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        p = Prefs(this)
        loadTheme()
        tts = TextToSpeech(this) { }
        setContent { App() }
    }

    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }

    // ---------- helpers ----------
    private fun loadTheme() {
        accentS.value = Color(Ui.col(p.g("th_accent"), 0xFFFF6FA5.toInt()))
        bg1S.value = Color(Ui.col(p.g("th_bg1"), 0xFF1A0B18.toInt()))
        bg2S.value = Color(Ui.col(p.g("th_bg2"), 0xFF3A1030.toInt()))
        cardS.value = Color(Ui.col(p.g("th_card"), 0xFF2B1226.toInt()))
        uiEn.value = p.g("ui_lang") == "en"
        window.statusBarColor = bg1S.value.toArgb()
        window.navigationBarColor = bg1S.value.toArgb()
    }

    private fun hex(c: Color): String = String.format("#%02X%02X%02X", (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
    private fun perm(s: String) = checkSelfPermission(s) == PackageManager.PERMISSION_GRANTED
    private fun perms(): List<String> {
        val l = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS,
            Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALENDAR,
            Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS, Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
        return l
    }
    private fun requestAll() { requestPermissions(perms().toTypedArray(), 1) }
    private fun notifListener(): Boolean = (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "").contains(packageName)
    private fun openUrl(u: String) { try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) } catch (e: Exception) {} }

    private fun toggleService() {
        if (CallService.running) startService(Intent(this, CallService::class.java).setAction(CallService.ACT_STOP))
        else try { startForegroundService(Intent(this, CallService::class.java)) } catch (e: Exception) { toast(L("Pehle permissions do", "Give permissions first")) }
    }

    private fun testRing() {
        if (!CallService.running) toast(L("Pehle START karo", "Start Mimiko first"))
        else startService(Intent(this, CallService::class.java).setAction(CallService.ACT_TEST))
    }

    private fun sendChat(t: String) {
        if (t.isBlank()) return
        if (!CallService.running) toast(L("Pehle Mimiko START karo", "Start Mimiko first"))
        else startService(Intent(this, CallService::class.java).setAction(CallService.ACT_CMD).putExtra("text", t.trim()))
    }

    private fun preview(id: String) {
        val T = tts ?: return
        T.setLanguage(Locale.forLanguageTag(p.g("tlang_$id")))
        T.setPitch(p.g("pitch_$id").toFloatOrNull() ?: 1f)
        T.setSpeechRate(p.g("rate_$id").toFloatOrNull() ?: 1f)
        val vn = p.g("voice_$id")
        if (vn.isNotBlank()) T.voices?.firstOrNull { it.name == vn }?.let { T.voice = it }
        val line = p.g("ring_$id").lines().firstOrNull { it.isNotBlank() } ?: Prefs.persona(id).title
        T.speak(line.replace("{owner}", p.g("owner")).replace("{caller}", "Rahul").replace("{name}", p.g("name")), TextToSpeech.QUEUE_FLUSH, null, "pv")
        toast(L("Awaaz nahi aaye to media volume badhao", "If silent, raise media volume"))
    }

    private fun setAccent(c: Color) { accentS.value = c; p.put("th_accent", hex(c)) }

    private fun applyTheme(v: List<String>) {
        p.put("th_accent", v[0]); p.put("th_bg1", v[1]); p.put("th_bg2", v[2]); p.put("th_card", v[3]); p.put("th_text", v[4])
        loadTheme()
    }

    // ---------- root ----------
    @Composable
    private fun App() {
        val accent by accentS
        val bg1 by bg1S
        val bg2 by bg2S
        val card by cardS
        MaterialTheme(colorScheme = darkColorScheme(
            primary = accent, onPrimary = Color.White, secondary = accent, secondaryContainer = accent.copy(alpha = 0.35f),
            onSecondaryContainer = Color.White, background = bg1, onBackground = Color.White, surface = card, onSurface = Color.White,
            surfaceVariant = card, onSurfaceVariant = Color(0xFFCCCCCC), outline = Color(0x55FFFFFF))) {
            var tab by remember { mutableStateOf(0) }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(bg1, bg2)))) {
                Scaffold(containerColor = Color.Transparent, contentColor = Color.White,
                    bottomBar = {
                        NavigationBar(containerColor = card, contentColor = Color.White) {
                            val tabs = listOf("🏠" to L("Home", "Home"), "🎭" to L("Character", "Character"), "⚡" to L("Auto", "Auto"),
                                "💬" to L("Chat", "Chat"), "⚙️" to L("Settings", "Settings"))
                            tabs.forEachIndexed { i, pr ->
                                NavigationBarItem(selected = tab == i, onClick = { tab = i },
                                    icon = { Text(pr.first, fontSize = 20.sp) }, label = { Text(pr.second, fontSize = 11.sp) })
                            }
                        }
                    }) { pad ->
                    Box(Modifier.padding(pad).fillMaxSize()) {
                        Crossfade(targetState = tab, animationSpec = tween(250), label = "tab") { t ->
                            when (t) {
                                0 -> HomeTab { tab = 3 }
                                1 -> CharTab()
                                2 -> AutoTab()
                                3 -> ChatTab()
                                else -> SettingsTab()
                            }
                        }
                    }
                }
            }
        }
    }

    // ---------- small building blocks ----------
    @Composable
    private fun Page(content: @Composable ColumnScope.() -> Unit) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) { content() }
    }

    @Composable
    private fun Sec(title: String, content: @Composable ColumnScope.() -> Unit) {
        Card(modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp), shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = cardS.value, contentColor = Color.White)) {
            Column(Modifier.padding(16.dp)) {
                Text(title, color = accentS.value, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Spacer(Modifier.height(8.dp))
                content()
            }
        }
    }

    @Composable
    private fun Btn(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
        Button(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accentS.value, contentColor = Color.White)) {
            Text(text, fontSize = 13.sp)
        }
    }

    @Composable
    private fun Chip(t: String) {
        Surface(shape = RoundedCornerShape(50), color = Color(0x26FFFFFF)) {
            Text(t, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), fontSize = 12.sp)
        }
    }

    @Composable
    private fun Step(label: String, ok: Boolean, act: () -> Unit) {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (ok) "✅" else "⬜", fontSize = 18.sp)
            Spacer(Modifier.width(10.dp))
            Text(label, modifier = Modifier.weight(1f), fontSize = 14.sp)
            if (!ok) TextButton(onClick = act) { Text("Allow") }
        }
    }

    @Composable
    private fun Tog(label: String, key: String) {
        var c by remember(key) { mutableStateOf(p.b(key)) }
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), fontSize = 14.sp)
            Switch(checked = c, onCheckedChange = { c = it; p.putB(key, it) })
        }
    }

    @Composable
    private fun PField(label: String, key: String, single: Boolean, pass: Boolean = false) {
        var v by remember(key) { mutableStateOf(p.g(key)) }
        OutlinedTextField(value = v, onValueChange = { v = it; p.put(key, it) }, label = { Text(label, fontSize = 12.sp) },
            singleLine = single, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            visualTransformation = if (pass) PasswordVisualTransformation() else VisualTransformation.None)
    }

    @Composable
    private fun Dropdown(label: String, items: List<String>, selected: Int, onPick: (Int) -> Unit) {
        var exp by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { exp = true }) { Text(label + ": " + items.getOrElse(selected) { "" }, fontSize = 13.sp) }
            DropdownMenu(expanded = exp, onDismissRequest = { exp = false }) {
                items.forEachIndexed { i, s -> DropdownMenuItem(text = { Text(s) }, onClick = { exp = false; onPick(i) }) }
            }
        }
    }

    @Composable
    private fun Bubble(mine: Boolean, text: String) {
        Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
            Surface(shape = RoundedCornerShape(18.dp), color = if (mine) accentS.value else cardS.value) {
                Text(text, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), fontSize = 15.sp)
            }
        }
    }

    // ---------- tabs ----------
    @Composable
    private fun HomeTab(goChat: () -> Unit) {
        var on by remember { mutableStateOf(CallService.running) }
        var heard by remember { mutableStateOf(p.g("heardlog")) }
        var tick by remember { mutableStateOf(0) }
        LaunchedEffect(Unit) { while (true) { on = CallService.running; heard = p.g("heardlog"); tick++; delay(1000) } }
        val tk = tick
        val inf = rememberInfiniteTransition()
        val pulse by inf.animateFloat(initialValue = 1f, targetValue = if (on) 1.14f else 1.03f,
            animationSpec = infiniteRepeatable(animation = tween(if (on) 900 else 2400, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse))
        val per = Prefs.persona(p.g("mood"))
        Page {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("👁️ Mimiko", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = accentS.value, modifier = Modifier.weight(1f))
                Text("Lv ${p.level()} ❤️", fontSize = 14.sp)
            }
            Text("ミミコ • Anime AI Call Assistant", fontSize = 12.sp, color = Color(0xB3FFFFFF))
            Spacer(Modifier.height(18.dp))
            Box(Modifier.fillMaxWidth().height(230.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(210.dp).scale(pulse).clip(CircleShape).background(accentS.value.copy(alpha = if (on) 0.22f else 0.10f)))
                Box(Modifier.size(150.dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(accentS.value, accentS.value.copy(alpha = 0.35f))))
                    .clickable { toggleService() }, contentAlignment = Alignment.Center) {
                    Text(if (on) "ON" else "OFF", fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
            Text(if (on) L("Mimiko sun rahi hai 🎧", "Mimiko is listening 🎧") else L("Orb dabao aur Mimiko START karo", "Tap the orb to start Mimiko"),
                modifier = Modifier.align(Alignment.CenterHorizontally), fontSize = 15.sp)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(per.emoji + " " + per.title)
                Chip("🎤 " + p.g("lang"))
                Chip(if (p.b("ai")) "🧠 AI ON" else "🧠 AI OFF")
            }
            Spacer(Modifier.height(14.dp))
            Sec(L("Quick actions", "Quick actions")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn("📞 Test ring", Modifier.weight(1f)) { testRing() }
                    Btn("💬 Chat", Modifier.weight(1f)) { goChat() }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn("🔊 Voice test", Modifier.weight(1f)) { preview(p.g("mood")) }
                    Btn("🛠 Advanced", Modifier.weight(1f)) { startActivity(Intent(this@HomeActivity, MainActivity::class.java)) }
                }
            }
            Sec(L("👂 Mimiko ne ye suna", "👂 What Mimiko heard")) {
                Text(if (heard.isBlank()) L("Abhi kuch nahi suna. 'Mimiko battery batao' bolo.", "Nothing yet. Say 'Mimiko battery'.") else heard, fontSize = 14.sp)
            }
            Sec(L("🧭 Setup wizard", "🧭 Setup wizard")) {
                val nm = getSystemService(NotificationManager::class.java)
                val pm = getSystemService(PowerManager::class.java)
                Step(L("Sab permissions (mic, call, SMS...)", "All permissions (mic, calls, SMS...)"), perms().all { perm(it) } && tk >= 0) { requestAll() }
                Step(L("Full-screen call screen (overlay)", "Full-screen call screen (overlay)"), Settings.canDrawOverlays(this@HomeActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                }
                Step(L("Battery: Unrestricted", "Battery: Unrestricted"), pm.isIgnoringBatteryOptimizations(packageName)) {
                    try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
                    catch (e: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }
                Step("Do Not Disturb access", nm.isNotificationPolicyAccessGranted) { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
                Step(L("Notification access (messages padhna)", "Notification access (read messages)"), notifListener()) { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                Step(L("Control access (dusre apps control)", "Control access (control other apps)"), MimikoAccess.inst != null) { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            }
        }
    }

    @Composable
    private fun CharTab() {
        var cur by remember { mutableStateOf(p.g("mood")) }
        val per = Prefs.persona(cur)
        var pitch by remember(cur) { mutableStateOf(p.g("pitch_$cur").toFloatOrNull() ?: 1f) }
        var rate by remember(cur) { mutableStateOf(p.g("rate_$cur").toFloatOrNull() ?: 1f) }
        Page {
            Text(L("🎭 Character chuno", "🎭 Choose character"), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = accentS.value)
            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(Prefs.PERSONAS) { pr ->
                    val sel = pr.id == cur
                    Card(modifier = Modifier.width(150.dp).clickable { cur = pr.id; p.put("mood", pr.id) }, shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = if (sel) accentS.value.copy(alpha = 0.40f) else cardS.value, contentColor = Color.White)) {
                        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(pr.emoji, fontSize = 44.sp)
                            Spacer(Modifier.height(6.dp))
                            Text(pr.title, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Sec(per.emoji + " " + per.title) {
                Btn("🔊 " + L("Preview sunao", "Preview"), Modifier.fillMaxWidth()) { preview(cur) }
                Spacer(Modifier.height(8.dp))
                Text(L("Pitch (patli / bhaari awaaz)", "Pitch") + ": " + f2(pitch), fontSize = 13.sp)
                Slider(value = pitch, onValueChange = { pitch = it; p.put("pitch_$cur", f2(it)) }, valueRange = 0.5f..1.8f)
                Text(L("Speed", "Speed") + ": " + f2(rate), fontSize = 13.sp)
                Slider(value = rate, onValueChange = { rate = it; p.put("rate_$cur", f2(it)) }, valueRange = 0.6f..1.5f)
                PField(L("Call aane par lines ({owner} {caller})", "Ring lines ({owner} {caller})"), "ring_$cur", false)
                PField(L("Call utha lene par", "When answered"), "ans_$cur", false)
                PField(L("Call kaat dene par", "When cut"), "cut_$cur", false)
                PField(L("Voice language (hi-IN, en-IN, ja-JP)", "Voice language (hi-IN, en-IN, ja-JP)"), "tlang_$cur", true)
            }
        }
    }

    @Composable
    private fun AutoTab() {
        Page {
            Text(L("⚡ Automations", "⚡ Automations"), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = accentS.value)
            Spacer(Modifier.height(12.dp))
            Sec(L("Features", "Features")) {
                Tog(L("Auto-cut mode (har call apne aap kate)", "Auto-cut mode (decline every call)"), "autocut")
                Tog(L("Gussa badhta jaye (call na uthao to)", "Escalating anger when unanswered"), "escalate")
                Tog(L("Private mode (announcement sirf earphone mein)", "Private mode (announce only on earphones)"), "private")
                Tog(L("Time ke hisaab se mood", "Mood by time of day"), "timemood")
                Tog(L("VIP: DND mein starred contacts ring karein", "VIP: starred contacts ring in DND"), "vipdnd")
                Tog(L("Flip karo to ring silent", "Flip phone to silence ring"), "flip")
                Tog(L("Phone 3 baar hilao to call cut", "Shake 3 times to cut call"), "shake")
                Tog(L("Cut/Miss par auto-SMS", "Auto-SMS on cut/miss"), "autosms")
                Tog(L("Aate messages padhke sunao", "Read incoming messages aloud"), "readmsg")
                Tog(L("Charger lagane/hatane par bolo", "Speak on charger plug/unplug"), "charger")
                Tog(L("Auto-answer (experimental)", "Auto-answer (experimental)"), "auto")
            }
            Sec(L("👥 Caller rules", "👥 Caller rules")) {
                Text(L("naam ya number = persona (ya cut). 'unknown' = anjaan number.", "name or number = persona (or cut). 'unknown' = unknown number."), fontSize = 12.sp)
                PField("Rules", "rules", false)
            }
            Sec(L("🔧 Shortcuts & Routines", "🔧 Shortcuts & Routines")) {
                PField("Shortcuts", "shortcuts", false)
                PField("Routines", "routines", false)
                PField(L("Message ka voice reply command", "Voice reply command"), "cmd_reply", true)
            }
            Sec(L("✉️ Auto-SMS text", "✉️ Auto-SMS text")) {
                PField(L("Default", "Default"), "sms_text", false)
                PField("Study mode", "sms_study", false)
                PField("Meeting mode", "sms_meet", false)
                PField("Driving mode", "sms_drive", false)
            }
            Sec(L("🌙 Schedule & SOS", "🌙 Schedule & SOS")) {
                Tog(L("Roz raat ko apne aap DND", "Nightly auto DND"), "sch_on")
                PField(L("Shuru (HH:MM)", "From (HH:MM)"), "sch_from", true)
                PField(L("Khatam (HH:MM)", "To (HH:MM)"), "sch_to", true)
                PField(L("Emergency numbers (comma se)", "Emergency numbers (comma separated)"), "sos_numbers", true)
                PField("SOS text", "sos_text", false)
            }
        }
    }

    @Composable
    private fun ChatTab() {
        val msgs = remember { mutableStateListOf<Pair<String, String>>() }
        var input by remember { mutableStateOf("") }
        val ls = rememberLazyListState()
        DisposableEffect(Unit) {
            val sync = {
                val copy = synchronized(ChatBus.msgs) { ArrayList(ChatBus.msgs) }
                msgs.clear(); msgs.addAll(copy)
            }
            sync()
            ChatBus.onChange = { runOnUiThread { sync() } }
            onDispose { ChatBus.onChange = null }
        }
        LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) ls.animateScrollToItem(msgs.size - 1) }
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text("💬 " + p.g("name") + " chat", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = accentS.value)
            LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp), state = ls, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (msgs.isEmpty()) item { Text(L("Yahan baatein dikhengi. Command ya sawaal type karo.", "Conversation shows here. Type a command or question."), fontSize = 13.sp) }
                items(msgs) { m -> Bubble(m.first == "u", m.second) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f),
                    placeholder = { Text(L("Kuch bolo ya type karo...", "Say or type something...")) })
                Spacer(Modifier.width(8.dp))
                Button(onClick = { sendChat(input); input = "" }, colors = ButtonDefaults.buttonColors(containerColor = accentS.value, contentColor = Color.White)) { Text("➤") }
            }
        }
    }

    @Composable
    private fun SettingsTab() {
        val langCodes = Prefs.LANGS.values.toList()
        var langIdx by remember { mutableStateOf(maxOf(0, langCodes.indexOf(p.g("lang")))) }
        var packIdx by remember { mutableStateOf(0) }
        val provs = listOf("gemini", "claude", "openai")
        var provIdx by remember { mutableStateOf(maxOf(0, provs.indexOf(p.g("ai_provider").lowercase()))) }
        var vstatus by remember { mutableStateOf(VoskEngine.status) }
        LaunchedEffect(Unit) { while (true) { vstatus = VoskEngine.status; delay(700) } }
        val a = accentS.value
        Page {
            Text(L("⚙️ Settings", "⚙️ Settings"), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = accentS.value)
            Spacer(Modifier.height(12.dp))
            Sec(L("🌐 App ki language", "🌐 App language")) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Btn("Hinglish", Modifier.weight(1f)) { uiEn.value = false; p.put("ui_lang", "hi") }
                    Btn("English", Modifier.weight(1f)) { uiEn.value = true; p.put("ui_lang", "en") }
                }
            }
            Sec(L("🎤 Listening (sunna)", "🎤 Listening")) {
                Tog(L("Hamesha sunna (pehle 'Mimiko' bolo)", "Always listening (say 'Mimiko' first)"), "always")
                Tog(L("Bina Mimiko bole bhi safe commands", "Safe commands without wake word"), "wakefree")
                Tog(L("Ringtone dabao jab Mimiko sun rahi ho", "Mute ringtone while listening"), "quiet")
                Tog(L("Offline engine (Vosk): behtar aur beep-free", "Offline engine (Vosk): better and beep-free"), "vosk")
                Btn(L("⬇ Offline model download (~40 MB)", "⬇ Download offline model (~40 MB)"), Modifier.fillMaxWidth()) { VoskEngine.download(this@HomeActivity, p.g("lang")) }
                Text(if (vstatus.isBlank()) (if (VoskEngine.ready(this@HomeActivity, p.g("lang"))) "✅ Model ready" else L("Model abhi download nahi hua", "Model not downloaded yet")) else vstatus, fontSize = 12.sp)
                Dropdown(L("Sunne ki language", "Listening language"), Prefs.LANGS.keys.toList(), langIdx) { i -> langIdx = i; p.put("lang", langCodes[i]) }
                Text(L("Offline engine abhi sirf Hindi aur English ke liye hai. Download ke baad STOP aur START karo.", "Offline engine supports Hindi and English only for now. After download, STOP and START Mimiko."), fontSize = 12.sp)
            }
            Sec(L("🗣 Mimiko ki language pack", "🗣 Mimiko language pack")) {
                val names = listOf("Hindi / Hinglish") + Prefs.PACKS.map { it.title }
                val ids = listOf("hi") + Prefs.PACKS.map { it.id }
                Dropdown("Language", names, packIdx) { packIdx = it }
                Btn(L("Pack lagao", "Apply pack"), Modifier.fillMaxWidth()) {
                    p.applyPack(ids[packIdx])
                    langIdx = maxOf(0, langCodes.indexOf(p.g("lang")))
                    toast(L("Pack lag gaya. Lines aur commands badal gaye.", "Pack applied. Lines and commands updated."))
                }
                Text(L("Is pack se Mimiko ki baat, call utha/kaat ke commands aur sunne ki language badalti hai.", "This changes Mimiko's lines, answer/cut commands and listening language."), fontSize = 12.sp)
            }
            Sec(L("🧠 AI dimaag", "🧠 AI brain")) {
                Tog(L("AI ON (natural baatein + commands)", "AI ON (natural talk + commands)"), "ai")
                Dropdown("Provider", listOf("Gemini (FREE ✅)", "Claude (paid)", "OpenAI-compatible (Groq...)"), provIdx) { i -> provIdx = i; p.put("ai_provider", provs[i]) }
                Spacer(Modifier.height(6.dp))
                Btn(L("🔑 Free Gemini key lo", "🔑 Get a free Gemini key"), Modifier.fillMaxWidth()) { openUrl("https://aistudio.google.com/api-keys") }
                PField("API key", "ai_key", true, true)
                PField(L("Model (khali = auto)", "Model (blank = auto)"), "ai_model", true)
                PField("OpenAI-compatible URL", "ai_url", true)
                Text(L("Gemini ki free key Google account se bina card ke milti hai. Key sirf is phone mein rehti hai.", "A Gemini key is free with a Google account, no card. The key stays only on this phone."), fontSize = 12.sp)
            }
            Sec(L("🎨 Theme (live)", "🎨 Theme (live)")) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((name, v) in Prefs.THEMES) Btn(name) { applyTheme(v) }
                }
                Spacer(Modifier.height(8.dp))
                Text("Accent: " + hex(a), fontSize = 13.sp)
                Slider(value = a.red, onValueChange = { setAccent(Color(it, a.green, a.blue)) })
                Slider(value = a.green, onValueChange = { setAccent(Color(a.red, it, a.blue)) })
                Slider(value = a.blue, onValueChange = { setAccent(Color(a.red, a.green, it)) })
            }
            Sec(L("🛠 Aur settings", "🛠 More settings")) {
                Btn(L("Advanced settings (commands, backup, photos)", "Advanced settings (commands, backup, photos)"), Modifier.fillMaxWidth()) {
                    startActivity(Intent(this@HomeActivity, MainActivity::class.java))
                }
            }
        }
    }
}
