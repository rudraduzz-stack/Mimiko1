package com.mimiko.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import java.util.*

class MainActivity : Activity() {
    private lateinit var p: Prefs
    private lateinit var content: LinearLayout
    private lateinit var cur: LinearLayout
    private val f = HashMap<String, EditText>()
    private lateinit var ringE: EditText
    private lateinit var ansE: EditText
    private lateinit var cutE: EditText
    private lateinit var pitchE: EditText
    private lateinit var rateE: EditText
    private lateinit var tlangE: EditText
    private lateinit var voiceSp: Spinner
    private lateinit var diag: TextView
    private lateinit var status: TextView
    private lateinit var power: Button
    private var voiceNames = listOf("Auto")
    private var curMood = "pyaari"
    private var tts: TextToSpeech? = null
    private var ttsOk = false
    private var accent = 0
    private var txt = 0
    private var cardC = 0
    private val h = Handler(Looper.getMainLooper())

    private fun dp(v: Int) = Ui.dp(this, v)
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
    private fun dim(): Int = (txt and 0x00FFFFFF) or 0xB3000000.toInt()
    private fun perm(s: String) = checkSelfPermission(s) == PackageManager.PERMISSION_GRANTED
    private fun mark(b: Boolean) = if (b) "✅" else "❌"

    // ---------- small UI builders ----------
    private fun card(title: String) {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = Ui.box(cardC, 20, this)
        c.setPadding(dp(16), dp(14), dp(16), dp(16))
        val lp = LinearLayout.LayoutParams(-1, -2); lp.setMargins(0, 0, 0, dp(14))
        content.addView(c, lp); cur = c
        val t = TextView(this); t.text = title; t.textSize = 17f; t.setTypeface(null, Typeface.BOLD); t.setTextColor(accent)
        cur.addView(t)
    }

    private fun lbl(t: String): TextView {
        val x = TextView(this); x.text = t; x.textSize = 12f; x.setTextColor(dim()); x.setPadding(0, dp(12), 0, dp(2))
        cur.addView(x); return x
    }

    private fun note(t: String) {
        val x = TextView(this); x.text = t; x.textSize = 13f; x.setTextColor(dim()); x.setPadding(0, dp(6), 0, 0); cur.addView(x)
    }

    private fun plain(multi: Boolean = false): EditText {
        val e = EditText(this)
        if (multi) { e.minLines = 2; e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE }
        e.setTextColor(txt); e.setHintTextColor(dim()); e.textSize = 15f
        e.background = Ui.box(0x22FFFFFF, 12, this); e.setPadding(dp(12), dp(10), dp(12), dp(10))
        cur.addView(e); return e
    }

    private fun edit(k: String, multi: Boolean = false): EditText {
        val e = plain(multi); e.setText(p.g(k)); f[k] = e; return e
    }

    private fun btn(t: String, a: () -> Unit): Button {
        val b = Button(this); b.text = t; b.isAllCaps = false; b.setTextColor(Color.WHITE)
        b.background = Ui.box(accent, 14, this); b.setOnClickListener { a() }
        val lp = LinearLayout.LayoutParams(-1, dp(48)); lp.topMargin = dp(8)
        cur.addView(b, lp); return b
    }

    private fun sw(t: String, k: String) {
        val s = Switch(this); s.text = t; s.setTextColor(txt); s.isChecked = p.b(k)
        s.setOnCheckedChangeListener { _, c -> p.putB(k, c) }
        s.setPadding(0, dp(8), 0, dp(8)); cur.addView(s)
    }

    private fun spin(items: List<String>): Spinner {
        val s = Spinner(this)
        s.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, items)
        cur.addView(s); return s
    }

    // ---------- screen ----------
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        p = Prefs(this)
        accent = Ui.col(p.g("th_accent"), 0xFFFF6FA5.toInt())
        txt = Ui.col(p.g("th_text"), Color.WHITE)
        cardC = Ui.col(p.g("th_card"), 0xFF2B1226.toInt())
        val bg1 = Ui.col(p.g("th_bg1"), 0xFF1A0B18.toInt())
        val bg2 = Ui.col(p.g("th_bg2"), 0xFF3A1030.toInt())
        window.statusBarColor = bg1; window.navigationBarColor = bg1

        val frame = FrameLayout(this)
        frame.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(bg1, bg2))
        val bu = p.g("bgUri")
        if (bu.isNotBlank()) {
            val iv = ImageView(this); iv.scaleType = ImageView.ScaleType.CENTER_CROP
            try { iv.setImageURI(Uri.parse(bu)) } catch (e: Exception) {}
            frame.addView(iv, FrameLayout.LayoutParams(-1, -1))
            val d = View(this); d.setBackgroundColor(0xAA000000.toInt()); frame.addView(d, FrameLayout.LayoutParams(-1, -1))
        }
        val sv = ScrollView(this)
        content = LinearLayout(this); content.orientation = LinearLayout.VERTICAL
        content.setPadding(dp(14), dp(28), dp(14), dp(40))
        sv.addView(content); frame.addView(sv, FrameLayout.LayoutParams(-1, -1)); setContentView(frame)

        // header
        val title = TextView(this); title.text = "👁️ Mimiko"; title.textSize = 32f
        title.setTypeface(null, Typeface.BOLD); title.setTextColor(accent); content.addView(title)
        val sub = TextView(this); sub.text = "ミミコ • Anime AI Call Assistant"; sub.setTextColor(dim()); sub.setPadding(0, 0, 0, dp(14))
        content.addView(sub)

        curMood = p.g("mood").let { m -> if (Prefs.PERSONAS.any { it.id == m }) m else "pyaari" }

        // CONTROL
        card("⚡ Control")
        status = TextView(this); status.textSize = 15f; status.setPadding(0, dp(8), 0, 0); cur.addView(status)
        power = btn("") { toggle() }
        btn("📞 Test ring (fake call)") {
            if (!CallService.running) toast("Pehle START dabao")
            else startService(Intent(this, CallService::class.java).setAction(CallService.ACT_TEST))
        }
        btn("🔊 Voice test (awaaz check)") { voiceTest() }
        btn("📜 Call history") {
            val l = p.hist()
            AlertDialog.Builder(this).setTitle("Call history")
                .setMessage(if (l.isEmpty()) "Abhi koi call nahi." else l.joinToString("\n\n"))
                .setPositiveButton("OK", null).setNegativeButton("Clear") { _, _ -> p.clearHist() }.show()
        }

        // SETUP + DIAG
        card("🛠 Setup (ek baar)")
        btn("1) Sab permissions do") {
            val l = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS)
            if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
            requestPermissions(l.toTypedArray(), 1)
        }
        btn("2) Full-screen call screen (overlay) allow") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        if (Build.VERSION.SDK_INT >= 34) btn("3) Full-screen notification allow") {
            try { startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName"))) } catch (e: Exception) {}
        }
        btn("4) Battery: Unrestricted") {
            try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            catch (e: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
        btn("5) Do Not Disturb access (silent/DND ke liye)") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }
        btn("⚙ Phone ki Text-to-speech settings") {
            try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) } catch (e: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        lbl("Status check")
        diag = TextView(this); diag.setTextColor(txt); diag.textSize = 13f; cur.addView(diag)

        // PERSONA
        card("🎭 Character & Voice")
        val ps = spin(Prefs.PERSONAS.map { it.emoji + " " + it.title })
        ps.setSelection(Prefs.PERSONAS.indexOfFirst { it.id == curMood })
        lbl("Call aane par bolne wali lines (har line alag; {owner} {caller})"); ringE = plain(true)
        lbl("Call utha lene par bolegi"); ansE = plain(true)
        lbl("Call kaat dene par bolegi"); cutE = plain(true)
        lbl("Pitch (0.5 bhaari awaaz, 1.0 normal, 1.6 patli)"); pitchE = plain()
        lbl("Speed (0.7 dheere, 1.0 normal, 1.4 tez)"); rateE = plain()
        lbl("Voice language (hi-IN, en-IN, en-GB, ja-JP)"); tlangE = plain()
        lbl("Voice (phone ki installed awaazein, ek-ek try karo)"); voiceSp = spin(listOf("Auto"))
        btn("🔄 Voice list refresh") { fillVoices() }
        loadMood()
        ps.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(a: AdapterView<*>?, v: View?, i: Int, id: Long) {
                val m = Prefs.PERSONAS[i].id
                if (m == curMood) return
                saveMood(); curMood = m; p.put("mood", m); loadMood(); fillVoices()
            }
            override fun onNothingSelected(a: AdapterView<*>?) {}
        }
        lbl("Caller photo / character image (poori screen par lagegi)")
        btn("🖼 Call screen photo chuno") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE) }, 7)
        }
        btn("Photo hatao (emoji use ho)") { p.put("charUri", ""); toast("Done") }
        note("Note: ye phone ki TTS awaazein hain, kisi character ki asli awaaz nahi. Madara-style jaisa effect pitch aur speed se aata hai.")

        // CALLER RULES
        card("👥 Caller rules")
        note("Har line: naam ya number = persona (ya cut). Pehli match jeetegi. 'unknown' = anjaan number.")
        edit("rules", true)

        // COMMANDS
        card("🎙 Commands & Modes")
        sw("Auto-cut mode (har call apne aap kate)", "autocut")
        sw("Hamesha sunna (sirf 'Mimiko' bolne par kaam)", "always")
        sw("Call ke dauraan bhi wake word zaroori", "wake")
        sw("Awaaz tez karke bolna (media volume boost)", "boost")
        sw("Auto-answer (experimental)", "auto")
        lbl("Wake words (comma se)"); edit("wake_words", true)
        lbl("Cut commands"); edit("cut", true)
        lbl("Answer commands"); edit("ans", true)
        lbl("Silent commands"); edit("cmd_silent", true)
        lbl("Vibrate commands"); edit("cmd_vibrate", true)
        lbl("Ring normal commands"); edit("cmd_normal", true)
        lbl("DND ON commands"); edit("cmd_dnd_on", true)
        lbl("DND OFF commands"); edit("cmd_dnd_off", true)
        lbl("Auto-cut ON commands"); edit("cmd_autocut_on", true)
        lbl("Auto-cut OFF commands"); edit("cmd_autocut_off", true)
        lbl("Time / Battery / Repeat commands"); edit("cmd_time", true); edit("cmd_battery", true); edit("cmd_repeat", true)
        lbl("Auto-answer greeting ({name} {owner})"); edit("greet", true)
        lbl("AI ka naam"); edit("name")
        lbl("Tumhara naam (owner)"); edit("owner")
        lbl("Sunne ki language (hi-IN, en-IN)"); edit("lang")
        note("Bolne ka tareeka: 'Mimiko silent kar do', 'Mimiko DND on', 'Mimiko auto cut on', 'Mimiko time batao', 'Mimiko battery'. Call aane par seedha 'utha lo' ya 'cut kar do'.")

        // LOOK
        card("🎨 Look & Theme (khud design karo)")
        val ts = spin(Prefs.THEMES.keys.toList())
        btn("Theme lagao") { applyTheme(ts.selectedItem.toString()) }
        lbl("Accent color (hex, jaise #FF6FA5)"); edit("th_accent")
        lbl("Background upar"); edit("th_bg1")
        lbl("Background neeche"); edit("th_bg2")
        lbl("Card color"); edit("th_card")
        lbl("Text color"); edit("th_text")
        btn("🖼 App background photo") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE) }, 8)
        }
        btn("Background photo hatao") { p.put("bgUri", ""); toast("Save + 'UI lagao' dabao") }
        btn("✨ UI lagao (colors apply)") { save(); recreate() }

        card("💾 Save")
        btn("Save karo") { save(); toast("Saved ✅") }
        note("Settings apne aap bhi save hoti hain jab app band karte ho.")

        tts = TextToSpeech(this) { st ->
            ttsOk = st == TextToSpeech.SUCCESS
            fillVoices(); refresh()
        }
    }

    // ---------- persona fields ----------
    private fun loadMood() {
        val m = curMood
        ringE.setText(p.g("ring_$m")); ansE.setText(p.g("ans_$m")); cutE.setText(p.g("cut_$m"))
        pitchE.setText(p.g("pitch_$m")); rateE.setText(p.g("rate_$m")); tlangE.setText(p.g("tlang_$m"))
    }

    private fun saveMood() {
        val m = curMood
        p.put("ring_$m", ringE.text.toString()); p.put("ans_$m", ansE.text.toString()); p.put("cut_$m", cutE.text.toString())
        p.put("pitch_$m", pitchE.text.toString()); p.put("rate_$m", rateE.text.toString()); p.put("tlang_$m", tlangE.text.toString())
        val v = voiceSp.selectedItem?.toString() ?: "Auto"
        p.put("voice_$m", if (v == "Auto") "" else v)
    }

    private fun save() {
        try { f.forEach { (k, e) -> p.put(k, e.text.toString()) }; saveMood() } catch (e: Exception) {}
    }

    private fun fillVoices() {
        val T = tts ?: return
        if (!::voiceSp.isInitialized || !::tlangE.isInitialized) return
        val lg = tlangE.text.toString().take(2)
        val vs = try { T.voices?.filter { it.locale.language == lg }?.map { it.name }?.sorted() ?: listOf() } catch (e: Exception) { listOf<String>() }
        voiceNames = listOf("Auto") + vs
        voiceSp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, voiceNames)
        voiceSp.setSelection(maxOf(0, voiceNames.indexOf(p.g("voice_$curMood"))))
    }

    private fun applyTheme(name: String) {
        val l = Prefs.THEMES[name] ?: return
        val keys = listOf("th_accent", "th_bg1", "th_bg2", "th_card", "th_text")
        keys.forEachIndexed { i, k -> f[k]?.setText(l[i]); p.put(k, l[i]) }
        save(); recreate()
    }

    private fun voiceTest() {
        save()
        val T = tts
        if (T == null || !ttsOk) { toast("Phone ka Text-to-speech engine nahi chal raha. 'Phone ki Text-to-speech settings' kholo aur Google engine chuno."); return }
        val r = T.setLanguage(Locale.forLanguageTag(p.g("tlang_$curMood")))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            toast("Is language ki voice data install nahi hai. TTS settings mein install karo.")
            T.setLanguage(Locale("en", "IN"))
        }
        T.setPitch(p.g("pitch_$curMood").toFloatOrNull() ?: 1f)
        T.setSpeechRate(p.g("rate_$curMood").toFloatOrNull() ?: 1f)
        val vn = p.g("voice_$curMood")
        if (vn.isNotBlank()) T.voices?.firstOrNull { it.name == vn }?.let { T.voice = it }
        val line = p.g("ring_$curMood").lines().firstOrNull { it.isNotBlank() } ?: "Hello"
        val say = line.replace("{owner}", p.g("owner")).replace("{caller}", "Rahul").replace("{name}", p.g("name"))
        toast("Awaaz nahi aaye to media volume badhao")
        T.speak(say, TextToSpeech.QUEUE_FLUSH, null, "t")
    }

    private fun toggle() {
        if (CallService.running) startService(Intent(this, CallService::class.java).setAction(CallService.ACT_STOP))
        else try { startForegroundService(Intent(this, CallService::class.java)) } catch (e: Exception) { toast("Pehle permissions do") }
        h.postDelayed({ refresh() }, 800)
    }

    private fun refresh() {
        if (!::diag.isInitialized) return
        val on = CallService.running
        status.text = if (on) "● ON — Mimiko sun rahi hai" else "● OFF — START dabao"
        status.setTextColor(if (on) 0xFF3DDC84.toInt() else 0xFFFF5252.toInt())
        power.text = if (on) "■ STOP Mimiko" else "▶ START Mimiko"
        val nm = getSystemService(NotificationManager::class.java)
        val pm = getSystemService(PowerManager::class.java)
        val lt = Locale.forLanguageTag(p.g("tlang_$curMood"))
        val ttsLine = if (!ttsOk) "❌ TTS engine nahi mila" else when (tts?.isLanguageAvailable(lt)) {
            TextToSpeech.LANG_AVAILABLE, TextToSpeech.LANG_COUNTRY_AVAILABLE, TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE -> "✅ Voice ready"
            else -> "❌ ${p.g("tlang_$curMood")} voice data nahi"
        }
        val err = p.g("lasterr")
        diag.text = listOf(
            "${mark(perm(Manifest.permission.RECORD_AUDIO))} Mic",
            "${mark(perm(Manifest.permission.READ_PHONE_STATE))} Phone state",
            "${mark(perm(Manifest.permission.ANSWER_PHONE_CALLS))} Call answer/cut",
            "${mark(perm(Manifest.permission.READ_CALL_LOG))} Call log (number)",
            "${mark(perm(Manifest.permission.READ_CONTACTS))} Contacts (naam)",
            "${mark(Settings.canDrawOverlays(this))} Full-screen overlay",
            "${mark(nm.isNotificationPolicyAccessGranted)} DND access",
            "${mark(pm.isIgnoringBatteryOptimizations(packageName))} Battery unrestricted",
            "${mark(SpeechRecognizer.isRecognitionAvailable(this))} Speech recognition",
            ttsLine,
            if (err.isNotBlank()) "⚠ Last error: $err" else "No errors"
        ).joinToString("\n")
    }

    override fun onResume() { super.onResume(); refresh() }
    override fun onPause() { save(); super.onPause() }
    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }

    override fun onRequestPermissionsResult(r: Int, ps: Array<out String>, g: IntArray) {
        super.onRequestPermissionsResult(r, ps, g); refresh()
    }

    override fun onActivityResult(r: Int, c: Int, d: Intent?) {
        if ((r == 7 || r == 8) && c == RESULT_OK) d?.data?.let {
            try { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) {}
            if (r == 7) { p.put("charUri", it.toString()); toast("Call screen photo set ✅") }
            else { p.put("bgUri", it.toString()); toast("Background set. 'UI lagao' dabao") }
        }
    }
}
