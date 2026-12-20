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
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.View
import android.view.ViewGroup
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
    private var skipSave = false
    private var pendingKey = ""
    private val h = Handler(Looper.getMainLooper())

    private fun dp(v: Int) = Ui.dp(this, v)
    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()
    private fun dim(): Int = (txt and 0x00FFFFFF) or 0xB3000000.toInt()
    private fun perm(s: String) = checkSelfPermission(s) == PackageManager.PERMISSION_GRANTED
    private fun mark(b: Boolean) = if (b) "✅" else "❌"
    private fun pick(code: Int) = startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply { type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE) }, code)
    private fun hardRecreate() { skipSave = true; recreate() }

    // ---------- builders ----------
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

    private fun styled(items: List<String>): ArrayAdapter<String> = object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, items) {
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = super.getView(position, convertView, parent) as TextView; v.setTextColor(txt); return v
        }
        override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
            val v = super.getDropDownView(position, convertView, parent) as TextView
            v.setTextColor(Color.BLACK); v.setBackgroundColor(Color.WHITE); return v
        }
    }

    private fun spin(items: List<String>): Spinner {
        val s = Spinner(this)
        s.adapter = styled(items)
        cur.addView(s); return s
    }

    private fun share(s: String) {
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s), "Share"))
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

        val title = TextView(this); title.text = "👁️ Mimiko"; title.textSize = 32f
        title.setTypeface(null, Typeface.BOLD); title.setTextColor(accent); content.addView(title)
        val sub = TextView(this); sub.text = "ミミコ • Anime AI Call Assistant • Lv ${p.level()} ❤️"
        sub.setTextColor(dim()); sub.setPadding(0, 0, 0, dp(14)); content.addView(sub)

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
        btn("🎤 Mic test (main kya sun rahi hu)") { micTest() }
        btn("💬 Chat with Mimiko") { startActivity(Intent(this, ChatActivity::class.java)) }
        btn("📜 Call history") {
            val l = p.hist()
            AlertDialog.Builder(this).setTitle("Call history")
                .setMessage(if (l.isEmpty()) "Abhi koi call nahi." else l.joinToString("\n\n"))
                .setPositiveButton("OK", null).setNegativeButton("Clear") { _, _ -> p.clearHist() }.show()
        }
        btn("📝 Mere notes") {
            val l = p.notes()
            AlertDialog.Builder(this).setTitle("Notes").setMessage(if (l.isEmpty()) "Koi note nahi. Bolo: Mimiko note likho ..." else l.joinToString("\n"))
                .setPositiveButton("OK", null).setNegativeButton("Clear") { _, _ -> p.put("notes", "") }.show()
        }

        // SETUP
        card("🛠 Setup (ek baar)")
        btn("1) Sab permissions do") {
            val l = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS,
                Manifest.permission.READ_CALENDAR, Manifest.permission.CALL_PHONE, Manifest.permission.SEND_SMS,
                Manifest.permission.ACCESS_FINE_LOCATION)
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
        btn("5) Do Not Disturb access (silent/DND)") { startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) }
        btn("6) Notification access (messages padhne ke liye)") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        btn("⚙ Phone ki Text-to-speech settings") {
            try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) } catch (e: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        note("Quick Settings (upar se swipe) mein Mimiko ka tile jodke ek tap se ON/OFF kar sakte ho.")
        lbl("Status check")
        diag = TextView(this); diag.setTextColor(txt); diag.textSize = 13f; cur.addView(diag)

        // LANGUAGE
        card("🌐 Language")
        lbl("Sunne ki language (tum kis language mein bolte ho)")
        val names = Prefs.LANGS.keys.toList(); val codes = Prefs.LANGS.values.toList()
        val ls = spin(names); ls.setSelection(maxOf(0, codes.indexOf(p.g("lang"))))
        ls.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(a: AdapterView<*>?, v: View?, i: Int, id: Long) { p.put("lang", codes[i]) }
            override fun onNothingSelected(a: AdapterView<*>?) {}
        }
        lbl("Doosri language bhi samjho (jaise en-IN, taaki English commands bhi chalein)"); edit("lang2")
        lbl("Language pack (lines + commands us language mein badal jayengi)")
        val packIds = listOf("hi") + Prefs.PACKS.map { it.id }
        val pk = spin(listOf("Hindi / Hinglish (default)") + Prefs.PACKS.map { it.title })
        btn("Pack lagao") { save(); p.applyPack(packIds[pk.selectedItemPosition]); hardRecreate() }
        note("App ke buttons Hinglish mein rehte hain. Pack se Mimiko ki baat aur commands badalte hain. Japanese mein sirf call utha/kaat aur naam wale commands diye hain, baaki commands tum khud likh sakte ho.")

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
        btn("🖼 Call screen photo (sabke liye)") { pick(7) }
        btn("Photo hatao (emoji use ho)") { p.put("charUri", ""); toast("Done") }
        note("Ye phone ki TTS awaazein hain, kisi character ki asli awaaz nahi. Madara, villain jaisa effect pitch aur speed se aata hai.")

        // RULES
        card("👥 Caller rules")
        note("Har line: naam ya number = persona (ya cut). Pehli match jeetegi. 'unknown' = anjaan number.")
        edit("rules", true)
        btn("👤 Kisi caller ki alag photo lagao") {
            val e = EditText(this); e.hint = "Naam ya number (jaise Mummy)"
            AlertDialog.Builder(this).setTitle("Kis caller ki photo?").setView(e)
                .setPositiveButton("Photo chuno") { _, _ ->
                    pendingKey = e.text.toString().trim().lowercase()
                    if (pendingKey.isNotBlank()) pick(9)
                }.setNegativeButton("Cancel", null).show()
        }
        btn("Saari caller photos hatao") { p.put("cphotos", ""); toast("Done") }

        // FEATURES
        card("✨ Features")
        sw("Auto-cut mode (har call apne aap kate)", "autocut")
        sw("Hamesha sunna (sirf 'Mimiko' bolne par kaam)", "always")
        sw("Call ke dauraan bhi wake word zaroori", "wake")
        sw("Bina Mimiko bole bhi safe commands chalein (DND, torch, volume, modes)", "wakefree")
        sw("Ringtone dabao jab Mimiko sun rahi ho (behtar listening)", "quiet")
        sw("Offline speech pehle try karo", "offline")
        sw("Awaaz tez karke bolna (volume boost)", "boost")
        sw("Gussa badhta jaye (call na uthao to)", "escalate")
        sw("Private mode (announcement sirf earphone mein)", "private")
        sw("Time ke hisaab se mood (subah pyaari, raat shy)", "timemood")
        sw("VIP: DND mein starred contacts aur baar-baar wale ring karein", "vipdnd")
        sw("Flip karo to ring silent", "flip")
        sw("Phone 3 baar hilao to call cut", "shake")
        sw("Cut/Miss hone par auto-SMS bhejo", "autosms")
        sw("Aate hue messages padhke sunao", "readmsg")
        sw("Charger lagane/hatane par bolo", "charger")
        sw("Auto-answer (experimental)", "auto")
        lbl("Auto-SMS ka text"); edit("sms_text", true)
        lbl("Study mode SMS"); edit("sms_study", true)
        lbl("Meeting mode SMS"); edit("sms_meet", true)
        lbl("Driving mode SMS"); edit("sms_drive", true)

        card("🌙 Schedule & SOS")
        sw("Roz raat ko apne aap DND (schedule)", "sch_on")
        lbl("Shuru (HH:MM)"); edit("sch_from")
        lbl("Khatam (HH:MM)"); edit("sch_to")
        lbl("Emergency numbers (comma se, jaise 98xxxxxxx,97xxxxxxx)"); edit("sos_numbers")
        lbl("Emergency SMS text"); edit("sos_text", true)
        note("'Mimiko emergency' bolne par ye SMS (location ke saath) in numbers par jayega. Sirf wake word ke saath chalta hai.")

        card("🧠 AI dimaag (Claude)")
        sw("AI se baatein aur natural commands (ON)", "ai")
        lbl("API key (Gemini FREE: aistudio.google.com/api-keys)"); edit("ai_key").inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        lbl("Provider: gemini (FREE) / claude / openai"); edit("ai_provider"); lbl("Model (khali chhodo = auto)"); edit("ai_model"); lbl("OpenAI-compatible URL (Groq/OpenRouter, sirf openai ke liye)"); edit("ai_url")
        note("Key sirf is phone mein rehti hai. 'Mimiko' ke baad jo command na samajh aaye wo AI ke paas jata hai, aur wo baat Anthropic ke server par jaati hai. Har sawaal par thode paise lagte hain. Backup mein key share nahi hoti.")

        card("⚡ Shortcuts & Routines")
        note("Shortcut: tumhara phrase kuch bhi kaam kar sakta hai. Routine: ek phrase se kai commands ek saath, ';' se alag.")
        lbl("Shortcuts"); edit("shortcuts", true)
        lbl("Routines"); edit("routines", true)
        lbl("Message ka voice reply (jaise: reply haan aa raha hu)"); edit("cmd_reply", true)

        // COMMANDS
        card("🎙 Commands (comma se, khud badlo)")
        lbl("Wake words"); edit("wake_words", true)
        lbl("Call cut"); edit("cut", true)
        lbl("Call answer"); edit("ans", true)
        val cmds = listOf("cmd_silent" to "Silent", "cmd_vibrate" to "Vibrate", "cmd_normal" to "Ring normal", "cmd_dnd_on" to "DND ON (jaise: 1 ghante ke liye DND on)",
            "cmd_dnd_off" to "DND OFF", "cmd_autocut_on" to "Auto-cut ON", "cmd_autocut_off" to "Auto-cut OFF", "cmd_torch_on" to "Torch ON",
            "cmd_torch_off" to "Torch OFF", "cmd_vol_up" to "Volume up", "cmd_vol_down" to "Volume down", "cmd_open" to "App kholo (jaise: WhatsApp kholo)",
            "cmd_timer" to "Timer (10 minute ka timer)", "cmd_alarm" to "Alarm (6 baje ka alarm)", "cmd_music" to "Music play/pause",
            "cmd_next" to "Next song", "cmd_prev" to "Previous song", "cmd_find" to "Find my phone", "cmd_find_stop" to "Find band karo",
            "cmd_note" to "Note likho", "cmd_notes_read" to "Notes padho", "cmd_call" to "Naam se call lagao", "cmd_sms" to "Naam ko SMS bhejo",
            "cmd_callback" to "Wapas call", "cmd_briefing" to "Briefing", "cmd_birthday" to "Birthday", "cmd_sos" to "Emergency SOS",
            "cmd_speaker_on" to "Speaker ON (call mein)", "cmd_speaker_off" to "Speaker OFF", "cmd_mic_mute" to "Mic mute (call mein)",
            "cmd_mic_unmute" to "Mic unmute", "cmd_mode_sleep" to "Sleep mode", "cmd_mode_study" to "Study mode", "cmd_mode_game" to "Gaming mode",
            "cmd_mode_meet" to "Meeting mode", "cmd_mode_drive" to "Driving mode", "cmd_mode_normal" to "Normal mode",
            "cmd_time" to "Time batao", "cmd_battery" to "Battery batao", "cmd_repeat" to "Dobara bolo")
        for ((k, l) in cmds) { lbl(l); edit(k, true) }
        lbl("Auto-answer greeting ({name} {owner})"); edit("greet", true)
        lbl("AI ka naam"); edit("name")
        lbl("Tumhara naam (owner)"); edit("owner")
        note("Bolne ka tareeka: 'Mimiko silent kar do', 'Mimiko 1 ghante ke liye DND on', 'Mimiko Rahul ko message bhejo ghar aa raha hu', 'Mimiko WhatsApp kholo'. Call aane par seedha 'utha lo' ya 'cut kar do'.")

        // LOOK
        card("🎨 Look & Theme (khud design karo)")
        val ts = spin(Prefs.THEMES.keys.toList())
        btn("Theme lagao") { applyTheme(ts.selectedItem.toString()) }
        lbl("Accent color (hex, jaise #FF6FA5)"); edit("th_accent")
        lbl("Background upar"); edit("th_bg1")
        lbl("Background neeche"); edit("th_bg2")
        lbl("Card color"); edit("th_card")
        lbl("Text color"); edit("th_text")
        btn("🖼 App background photo") { pick(8) }
        btn("Background photo hatao") { p.put("bgUri", ""); toast("Save + 'UI lagao' dabao") }
        btn("✨ UI lagao (colors apply)") { save(); recreate() }

        card("💾 Backup & Share")
        btn("📤 Poori settings backup/share") { save(); share(p.export()) }
        btn("🎭 Sirf current character share") { save(); share(p.export(curMood)) }
        btn("📥 Restore / character import (paste)") {
            val e = EditText(this); e.hint = "Yahan backup text paste karo"; e.minLines = 4
            AlertDialog.Builder(this).setTitle("Restore").setView(e)
                .setPositiveButton("Lagao") { _, _ ->
                    try { val n = p.import(e.text.toString().trim()); toast("$n settings mil gayi"); hardRecreate() }
                    catch (x: Exception) { toast("Ye valid backup nahi hai") }
                }.setNegativeButton("Cancel", null).show()
        }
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
        voiceSp.adapter = styled(voiceNames)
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

    private fun micTest() {
        if (!perm(Manifest.permission.RECORD_AUDIO)) { toast("Pehle mic permission do"); return }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { toast("Phone mein speech recognition nahi hai. Google app update karo."); return }
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        r.setRecognitionListener(object : RecognitionListener {
            override fun onResults(b: Bundle?) {
                val l = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                AlertDialog.Builder(this@MainActivity).setTitle("Maine ye suna")
                    .setMessage(if (l.isNullOrEmpty()) "Kuch samajh nahi aaya" else l.joinToString("\n")).setPositiveButton("OK", null).show()
                r.destroy()
            }
            override fun onError(e: Int) { toast("Mic error code $e. Phone ya Google app check karo."); r.destroy() }
            override fun onReadyForSpeech(q: Bundle?) { toast("🎤 Ab bolo: Mimiko call cut kar do") }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(v: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(b: Bundle?) {}
            override fun onEvent(t: Int, q: Bundle?) {}
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, p.g("lang"))
            .putExtra("android.speech.extra.ADDITIONAL_LANGUAGES", p.g("lang2").split(",").map { it.trim() }.filter { it.isNotBlank() }.toTypedArray())
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5))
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
        val nl = (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "").contains(packageName)
        val err = p.g("lasterr"); val hl = p.g("heardlog")
        diag.text = listOf(
            "${mark(perm(Manifest.permission.RECORD_AUDIO))} Mic",
            "${mark(perm(Manifest.permission.READ_PHONE_STATE))} Phone state",
            "${mark(perm(Manifest.permission.ANSWER_PHONE_CALLS))} Call answer/cut",
            "${mark(perm(Manifest.permission.READ_CALL_LOG))} Call log (number)",
            "${mark(perm(Manifest.permission.READ_CONTACTS))} Contacts (naam)",
            "${mark(perm(Manifest.permission.SEND_SMS))} SMS bhejna",
            "${mark(perm(Manifest.permission.CALL_PHONE))} Call lagana",
            "${mark(perm(Manifest.permission.READ_CALENDAR))} Calendar",
            "${mark(perm(Manifest.permission.ACCESS_FINE_LOCATION))} Location (SOS)",
            "${mark(Settings.canDrawOverlays(this))} Full-screen overlay",
            "${mark(nm.isNotificationPolicyAccessGranted)} DND access",
            "${mark(nl)} Notification access",
            "${mark(pm.isIgnoringBatteryOptimizations(packageName))} Battery unrestricted",
            "${mark(SpeechRecognizer.isRecognitionAvailable(this))} Speech recognition",
            ttsLine,
            if (hl.isNotBlank()) "👂 Mimiko ne ye suna (naya neeche):\n" + hl else "👂 Abhi kuch nahi suna",
            if (err.isNotBlank()) "⚠ Last error: $err" else "No errors"
        ).joinToString("\n")
    }

    override fun onResume() { super.onResume(); refresh() }
    override fun onPause() { if (!skipSave) save(); super.onPause() }
    override fun onDestroy() { tts?.shutdown(); super.onDestroy() }

    override fun onRequestPermissionsResult(r: Int, ps: Array<out String>, g: IntArray) {
        super.onRequestPermissionsResult(r, ps, g); refresh()
    }

    override fun onActivityResult(r: Int, c: Int, d: Intent?) {
        if ((r == 7 || r == 8 || r == 9) && c == RESULT_OK) d?.data?.let {
            try { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) {}
            when (r) {
                7 -> { p.put("charUri", it.toString()); toast("Call screen photo set ✅") }
                8 -> { p.put("bgUri", it.toString()); toast("Background set. 'UI lagao' dabao") }
                else -> { p.put("cphotos", (p.g("cphotos") + "\n" + pendingKey + "|" + it.toString()).trim()); toast("Caller photo set ✅") }
            }
        }
    }
}
