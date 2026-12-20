package com.mimiko.app

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.LocationManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.*
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import java.text.SimpleDateFormat
import java.util.*

class CallService : Service() {
    companion object {
        const val ACT_ANSWER = "com.mimiko.ANSWER"
        const val ACT_CUT = "com.mimiko.CUT"
        const val ACT_STOP = "com.mimiko.STOP"
        const val ACT_TEST = "com.mimiko.TEST"
        const val ACT_SPEAK = "com.mimiko.SPEAK"
        const val ACT_FINDSTOP = "com.mimiko.FINDSTOP"
        const val ACT_CMD = "com.mimiko.CMD"
        var running = false
    }

    private lateinit var prefs: Prefs
    private var tts: TextToSpeech? = null
    private var ttsOk = false
    private var sr: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())
    private var ringing = false
    private var inCall = false
    private var test = false
    private var speaking = false
    private var announced = false
    private var known = true
    private var recorded = false
    private var firstTime = false
    private var flipped = false
    private var number: String? = null
    private var caller = ""
    private var tpl = ""
    private var callMood: String? = null
    private var lastEnd = 0L
    private var lastCmd = 0L
    private var deafUntil = 0L
    private var shakes = 0
    private var lastShake = 0L
    private var savedVol = -1
    private var ringerSaved = -1
    private var escLevel = 0
    private var lastSpoken = ""
    private var overlay: View? = null
    private var finder: Ringtone? = null
    private var torchOn = false
    private var lastMissedNum: String? = null
    private val recent = HashMap<String, MutableList<Long>>()
    private val smsSent = HashMap<String, Long>()

    private val am: AudioManager get() = getSystemService(AudioManager::class.java)
    private val nmgr: NotificationManager get() = getSystemService(NotificationManager::class.java)

    // ---------- receivers ----------
    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val num = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
            when (i.getStringExtra(TelephonyManager.EXTRA_STATE)) {
                TelephonyManager.EXTRA_STATE_RINGING ->
                    if (!test && SystemClock.elapsedRealtime() - lastEnd > 1500) ring(num)
                TelephonyManager.EXTRA_STATE_OFFHOOK -> if (ringing && !test) {
                    ringing = false; inCall = true; stopRingFx(); log("Uthaya (phone se)"); dismissRing()
                }
                TelephonyManager.EXTRA_STATE_IDLE -> if (!test) {
                    if (ringing) { log("Missed / Rejected"); autoSms(); notifyCallback() }
                    endAll()
                }
            }
        }
    }

    private val pwr = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (!prefs.b("charger") || ringing || inCall) return
            when (i.action) {
                Intent.ACTION_POWER_CONNECTED -> speak(t("चार्जिंग शुरू, थैंक यू!", "Charging started, thank you!"))
                Intent.ACTION_POWER_DISCONNECTED -> speak(t("चार्जर हटा दिया।", "Charger removed."))
                Intent.ACTION_BATTERY_LOW -> speak(t("बैटरी बहुत कम है, प्लीज़ चार्ज करो!", "Battery is very low, please charge me!"))
            }
        }
    }

    private val sl = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            if (!ringing) return
            val x = e.values[0]; val y = e.values[1]; val z = e.values[2]
            if (prefs.b("flip") && z < -8f && !flipped) { flipped = true; silenceRing() }
            val g = Math.sqrt((x * x + y * y + z * z).toDouble())
            if (prefs.b("shake") && g > 25) {
                val now = SystemClock.elapsedRealtime()
                if (now - lastShake > 200) {
                    shakes = if (now - lastShake < 1000) shakes + 1 else 1
                    lastShake = now
                    if (shakes >= 3) { shakes = 0; log("Shake se cut"); cutCall() }
                }
            }
        }
        override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    }

    private val tick = object : Runnable {
        override fun run() { try { poll() } catch (e: Exception) {}; main.postDelayed(this, 30000) }
    }
    private val escRun = Runnable { escalate() }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        running = true
        nmgr.createNotificationChannel(NotificationChannel("svc", "Mimiko", NotificationManager.IMPORTANCE_LOW))
        nmgr.createNotificationChannel(NotificationChannel("ring", "Incoming call", NotificationManager.IMPORTANCE_HIGH))
        nmgr.createNotificationChannel(NotificationChannel("info", "Mimiko alerts", NotificationManager.IMPORTANCE_DEFAULT))
        val n = Notification.Builder(this, "svc").setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Mimiko ON").setContentText("Main sun rahi hu").setOngoing(true).build()
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(1, n)
        } catch (e: Exception) { prefs.put("lasterr", "Service start fail: " + e.message); stopSelf(); return }
        tts = TextToSpeech(this) { s ->
            ttsOk = s == TextToSpeech.SUCCESS
            if (!ttsOk) prefs.put("lasterr", "TTS engine start nahi hua")
        }
        val f = IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
        val f2 = IntentFilter(Intent.ACTION_POWER_CONNECTED)
        f2.addAction(Intent.ACTION_POWER_DISCONNECTED); f2.addAction(Intent.ACTION_BATTERY_LOW)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(rx, f, Context.RECEIVER_EXPORTED); registerReceiver(pwr, f2, Context.RECEIVER_EXPORTED)
        } else { registerReceiver(rx, f); registerReceiver(pwr, f2) }
        main.postDelayed(tick, 5000)
        if (prefs.b("always")) main.postDelayed({ startListen() }, 1500)
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        when (i?.action) {
            ACT_ANSWER -> answerCall()
            ACT_CUT -> cutCall()
            ACT_STOP -> stopSelf()
            ACT_FINDSTOP -> findOff()
            ACT_SPEAK -> if (!ringing && !inCall && !speaking) {
                val a = i?.getStringExtra("app") ?: ""; val ti = i?.getStringExtra("title") ?: ""; val tx = i?.getStringExtra("text") ?: ""
                speak(t("$a पर $ti का मैसेज: $tx", "$a message from $ti: $tx"))
            }
            ACT_CMD -> {
                val tx = (i?.getStringExtra("text") ?: "").trim()
                if (tx.isNotEmpty()) {
                    ChatBus.add("u", tx)
                    val x = tx.lowercase()
                    if (!(runShortcut(x) || runRoutine(x) || command(x, true, false))) askAi(nameFrom(x).ifBlank { x })
                }
            }
            ACT_TEST -> if (!ringing && !inCall) {
                test = true; ringing = true; caller = "राहुल (टेस्ट)"; number = "9876543210"; callMood = null
                escLevel = 0; flipped = false; startRingFx()
                tpl = pick("ring_" + curMood()); showRing(); announce()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        main.removeCallbacks(tick); main.removeCallbacks(escRun)
        restoreVol(); removeOverlay(); findOff(); stopRingFx()
        try { unregisterReceiver(rx); unregisterReceiver(pwr) } catch (e: Exception) {}
        try { sr?.destroy() } catch (e: Exception) {}
        VoskEngine.stop()
        tts?.shutdown()
        super.onDestroy()
    }

    // ---------- helpers ----------
    private fun curMood(): String {
        callMood?.let { return it }
        if (prefs.b("timemood")) {
            val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            return when { h in 5..10 -> "pyaari"; h in 18..22 -> "bindaas"; h >= 23 || h < 5 -> "shy"; else -> prefs.g("mood") }
        }
        return prefs.g("mood")
    }
    private fun fmt(s: String) = s.replace("{owner}", prefs.g("owner")).replace("{caller}", caller).replace("{name}", prefs.g("name"))
    private fun pick(k: String): String = prefs.g(k).split("\n").filter { it.isNotBlank() }.ifEmpty { listOf("") }.random()
    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    private fun t(hi: String, en: String): String = if (prefs.g("tlang_" + curMood()).startsWith("en")) en else hi
    private fun log(action: String) = prefs.addHist(action, caller.ifBlank { "?" })
    private fun active() = ringing || inCall || prefs.b("always")

    private fun nz(s: String): String = s.lowercase().replace("ँ", "ं").replace("़", "").replace(Regex("[^\\p{L}\\p{M}\\p{N}]"), "")
    private fun dist(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) {
                val tmp = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return d[b.length]
    }
    private fun fuzzy(t: String, k: String): Boolean {
        val n = k.length
        for (len in (n - 1)..(n + 1)) {
            if (len < 1 || len > t.length) continue
            for (i in 0..(t.length - len)) if (dist(t.substring(i, i + len), k) <= 1) return true
        }
        return false
    }
    private fun has(t: String, list: String): Boolean {
        val raw = t.lowercase(); val flat = nz(t)
        return list.split(",").any { w ->
            val k = w.trim().lowercase(); val kn = nz(k)
            k.isNotEmpty() && (raw.contains(k) || flat.contains(kn) || (kn.length >= 6 && fuzzy(flat, kn)))
        }
    }
    private fun kwOf(t: String, list: String): String? = list.split(",").map { it.trim().lowercase() }.firstOrNull { it.isNotEmpty() && t.contains(it) }

    private fun lookup(num: String?): String? {
        if (num.isNullOrBlank() || !granted(Manifest.permission.READ_CONTACTS)) return null
        return try {
            val u = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(num))
            contentResolver.query(u, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (e: Exception) { null }
    }

    private fun numberOf(name: String): String? {
        if (name.isBlank() || !granted(Manifest.permission.READ_CONTACTS)) return null
        return try {
            contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?", arrayOf("%$name%"), null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (e: Exception) { null }
    }

    private fun matches(key: String): Boolean {
        val nm = caller.lowercase(); val digits = (number ?: "").filter { it.isDigit() }
        return when {
            key == "unknown" -> !known
            key == "*" -> true
            key.all { it.isDigit() || it == '+' } -> digits.isNotEmpty() && digits.endsWith(key.filter { it.isDigit() })
            else -> nm.contains(key)
        }
    }

    private fun rule(): String? {
        for (ln in prefs.g("rules").lines()) {
            val s = ln.trim()
            if (s.isEmpty() || s.startsWith("#")) continue
            val i = s.lastIndexOf('=')
            if (i <= 0) continue
            if (matches(s.substring(0, i).trim().lowercase())) return s.substring(i + 1).trim().lowercase()
        }
        return null
    }

    private fun photoFor(): String {
        for (ln in prefs.g("cphotos").lines()) {
            val i = ln.indexOf('|')
            if (i <= 0) continue
            if (matches(ln.substring(0, i).trim().lowercase())) return ln.substring(i + 1).trim()
        }
        return ""
    }

    private fun applyRule(r: String?) { callMood = if (r != null && Prefs.PERSONAS.any { it.id == r }) r else null }

    private fun headset(): Boolean = try {
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
    } catch (e: Exception) { false }

    // ---------- call flow ----------
    private fun recordNumber() {
        val n = number ?: return
        if (recorded) return
        recorded = true
        firstTime = !prefs.seen(n) && lookup(n) == null
        prefs.addSeen(n)
        val l = recent.getOrPut(n) { ArrayList() }
        val now = System.currentTimeMillis()
        l.add(now); l.removeAll { now - it > 600000 }
    }

    private fun extraLine(): String {
        val n = number ?: return ""
        if ((recent[n]?.size ?: 0) >= 3) return " " + t("ये नंबर बार-बार कॉल कर रहा है, शायद ज़रूरी है।", "This number keeps calling, it may be urgent.")
        if (firstTime) return " " + t("ये नंबर पहली बार कॉल कर रहा है।", "This number is calling for the first time.")
        return ""
    }

    private fun ring(num: String?) {
        if (num != null) number = num
        val cn = lookup(number)
        val nm = cn ?: number ?: "अनजान नंबर"
        known = cn != null || number == null
        val fresh = !ringing
        if (fresh) { ringing = true; caller = nm; announced = false; recorded = false; escLevel = 0; flipped = false; startRingFx() }
        else if (nm == caller) return
        else caller = nm
        recordNumber()
        val r = rule()
        if (prefs.b("autocut") || r == "cut") { autoCut(); return }
        applyRule(r)
        tpl = pick("ring_" + curMood())
        showRing()
        if (fresh) { if (number == null) main.postDelayed({ if (ringing) announce() }, 900) else announce() }
    }

    private fun startRingFx() {
        if (!test && prefs.b("quiet")) try {
            if (am.ringerMode == AudioManager.RINGER_MODE_NORMAL) { ringerSaved = AudioManager.RINGER_MODE_NORMAL; am.ringerMode = AudioManager.RINGER_MODE_VIBRATE }
        } catch (e: Exception) {}
        if (prefs.b("flip") || prefs.b("shake")) try {
            val s = getSystemService(SensorManager::class.java)
            s.registerListener(sl, s.getDefaultSensor(Sensor.TYPE_ACCELEROMETER), SensorManager.SENSOR_DELAY_NORMAL)
        } catch (e: Exception) {}
        main.removeCallbacks(escRun)
        if (prefs.b("escalate")) main.postDelayed(escRun, 14000)
    }

    private fun stopRingFx() {
        main.removeCallbacks(escRun)
        try { getSystemService(SensorManager::class.java).unregisterListener(sl) } catch (e: Exception) {}
        if (ringerSaved >= 0) {
            try { if (am.ringerMode == AudioManager.RINGER_MODE_VIBRATE) am.ringerMode = ringerSaved } catch (e: Exception) {}
            ringerSaved = -1
        }
    }

    private fun escalate() {
        if (!ringing || !prefs.b("escalate")) return
        if (speaking) { main.postDelayed(escRun, 4000); return }
        escLevel++
        if (escLevel > 3) return
        callMood = "gussa"
        tpl = pick("ring_gussa")
        showRing()
        speak(fmt(tpl)) { startListen() }
        main.postDelayed(escRun, 14000)
    }

    private fun silenceRing() {
        try { am.ringerMode = AudioManager.RINGER_MODE_SILENT } catch (e: Exception) {}
        main.removeCallbacks(escRun)
        log("Flip se silent")
    }

    private fun autoCut() {
        log("Auto-cut")
        doEnd()
        speak(fmt(pick("cut_" + curMood())))
        endAll()
    }

    private fun showRing() {
        val line = fmt(tpl)
        val ci = Intent(this, CallScreenActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("name", caller).putExtra("num", number ?: "").putExtra("line", line)
            .putExtra("mood", curMood()).putExtra("photo", photoFor())
        val fs = PendingIntent.getActivity(this, 1, ci, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun act(a: String, c: Int) = PendingIntent.getService(this, c, Intent(this, CallService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, "ring").setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle(caller).setContentText(line).setCategory(Notification.CATEGORY_CALL).setOngoing(true)
            .setFullScreenIntent(fs, true)
            .addAction(android.R.drawable.ic_menu_call, "उठाओ", act(ACT_ANSWER, 2))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "काटो", act(ACT_CUT, 3)).build()
        nmgr.notify(2, n)
        removeOverlay()
        if (!Settings.canDrawOverlays(this)) { prefs.put("lasterr", "Overlay permission nahi, isliye call screen chhoti dikhegi"); return }
        val locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        if (locked) {
            try { startActivity(ci) } catch (e: Exception) { prefs.put("lasterr", "lockscreen: " + e.message) }
        } else {
            try {
                val v = Ui.callView(this, prefs, caller, number ?: "", line, curMood(), photoFor(), { answerCall() }, { cutCall() })
                val lp = WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                    PixelFormat.TRANSLUCENT)
                getSystemService(WindowManager::class.java).addView(v, lp)
                overlay = v
            } catch (e: Exception) { prefs.put("lasterr", "overlay: " + e.message) }
        }
    }

    private fun removeOverlay() {
        overlay?.let { try { getSystemService(WindowManager::class.java).removeView(it) } catch (e: Exception) {} }
        overlay = null
    }

    private fun announce() {
        if (announced) return
        announced = true
        if (prefs.b("auto") && !test) { main.postDelayed({ if (ringing) answerCall(true) }, 2500); return }
        if (prefs.b("private") && !headset()) { startListen(); return }
        speak(fmt(tpl) + extraLine()) { startListen() }
    }

    fun answerCall(auto: Boolean = false) {
        if (!ringing) return
        prefs.bump()
        if (test) { speak(fmt(pick("ans_" + curMood()))); endAll(); return }
        try {
            if (granted(Manifest.permission.ANSWER_PHONE_CALLS))
                getSystemService(TelecomManager::class.java).acceptRingingCall()
        } catch (e: SecurityException) {}
        log(if (auto) "Auto-answer" else "Uthaya")
        ringing = false; inCall = true; stopRingFx(); dismissRing()
        if (auto) main.postDelayed({
            try { am.isSpeakerphoneOn = true } catch (e: Exception) {}
            speak(fmt(prefs.g("greet")))
        }, 1500)
        else speak(fmt(pick("ans_" + curMood())))
    }

    private fun doEnd() {
        try {
            if (granted(Manifest.permission.ANSWER_PHONE_CALLS))
                getSystemService(TelecomManager::class.java).endCall()
        } catch (e: SecurityException) {}
    }

    fun cutCall() {
        if (!ringing && !inCall) return
        prefs.bump()
        val wasRinging = ringing
        log("Kaata")
        if (!test) doEnd()
        if (wasRinging) { autoSms(); notifyCallback() }
        speak(fmt(pick("cut_" + curMood())))
        endAll()
    }

    private fun endAll() {
        ringing = false; inCall = false; test = false; number = null; announced = false; callMood = null
        lastEnd = SystemClock.elapsedRealtime()
        stopRingFx()
        if (!prefs.b("always")) stopListen()
        dismissRing()
    }

    private fun dismissRing() {
        nmgr.cancel(2)
        removeOverlay()
        CallScreenActivity.cur?.finish()
    }

    @Suppress("DEPRECATION")
    private fun smsMgr(): SmsManager =
        if (Build.VERSION.SDK_INT >= 31) getSystemService(SmsManager::class.java) else SmsManager.getDefault()

    private fun sendSms(num: String, text: String): Boolean {
        if (!granted(Manifest.permission.SEND_SMS)) { prefs.put("lasterr", "SMS permission nahi"); return false }
        return try { val s = smsMgr(); s.sendMultipartTextMessage(num, null, s.divideMessage(text), null, null); true }
        catch (e: Exception) { prefs.put("lasterr", "SMS fail: " + e.message); false }
    }

    private fun autoSms() {
        val n = number ?: return
        if (!prefs.b("autosms") || test || n.filter { it.isDigit() }.length < 7) return
        val now = System.currentTimeMillis()
        if (now - (smsSent[n] ?: 0L) < 600000) return
        smsSent[n] = now
        if (sendSms(n, prefs.g("sms_active").ifBlank { prefs.g("sms_text") })) log("Auto-SMS bheja")
    }

    private fun notifyCallback() {
        val n = number ?: return
        if (test) return
        lastMissedNum = n
        val di = Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(n))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pi = PendingIntent.getActivity(this, 5, di, PendingIntent.FLAG_IMMUTABLE)
        nmgr.notify(3, Notification.Builder(this, "info").setSmallIcon(android.R.drawable.sym_call_missed)
            .setContentTitle("Mimiko: $caller").setContentText(t("वापस कॉल करना है? टैप करो।", "Tap to call back."))
            .setContentIntent(pi).setAutoCancel(true).build())
    }

    // ---------- voice out ----------
    private fun boostVol() {
        if (!prefs.b("boost") || savedVol >= 0 || headset()) return
        try {
            savedVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0)
        } catch (e: Exception) {}
    }

    private fun restoreVol() {
        if (savedVol < 0) return
        try { am.setStreamVolume(AudioManager.STREAM_MUSIC, savedVol, 0) } catch (e: Exception) {}
        savedVol = -1
    }

    private fun finishSpeak(done: (() -> Unit)?) {
        speaking = false
        deafUntil = SystemClock.elapsedRealtime() + 1200
        restoreVol()
        if (active()) startListen()
        done?.invoke()
    }

    private fun speak(text: String, done: (() -> Unit)? = null) {
        lastSpoken = text
        ChatBus.add("m", text)
        val T = tts
        if (T == null || !ttsOk) { prefs.put("lasterr", "TTS engine ready nahi hai"); finishSpeak(done); return }
        val m = curMood()
        val lang = prefs.g("tlang_$m")
        val r = T.setLanguage(Locale.forLanguageTag(lang))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            prefs.put("lasterr", "Voice data missing: $lang (Settings > Text-to-speech mein install karo)")
            T.setLanguage(Locale("en", "IN"))
        }
        T.setPitch(prefs.g("pitch_$m").toFloatOrNull() ?: 1f)
        T.setSpeechRate(prefs.g("rate_$m").toFloatOrNull() ?: 1f)
        val vn = prefs.g("voice_$m")
        if (vn.isNotBlank()) T.voices?.firstOrNull { it.name == vn }?.let { T.voice = it }
        T.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        boostVol()
        stopListen()
        val id = UUID.randomUUID().toString()
        T.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(u: String?) { speaking = true }
            override fun onDone(u: String?) { main.post { finishSpeak(done) } }
            @Deprecated("x") override fun onError(u: String?) { main.post { finishSpeak(done) } }
        })
        speaking = true
        if (T.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) {
            prefs.put("lasterr", "speak() fail hua"); finishSpeak(done)
        }
    }

    // ---------- device actions ----------
    private fun setDndRaw(on: Boolean): Boolean {
        val n = nmgr
        if (!n.isNotificationPolicyAccessGranted) return false
        if (on && prefs.b("vipdnd")) {
            n.notificationPolicy = NotificationManager.Policy(
                NotificationManager.Policy.PRIORITY_CATEGORY_CALLS or NotificationManager.Policy.PRIORITY_CATEGORY_REPEAT_CALLERS or
                    NotificationManager.Policy.PRIORITY_CATEGORY_ALARMS,
                NotificationManager.Policy.PRIORITY_SENDERS_STARRED, NotificationManager.Policy.PRIORITY_SENDERS_STARRED)
            n.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
        } else n.setInterruptionFilter(if (on) NotificationManager.INTERRUPTION_FILTER_NONE else NotificationManager.INTERRUPTION_FILTER_ALL)
        return true
    }

    private fun duration(x: String): Long? {
        val m = Regex("(\\d+)\\s*(second|sec|सेकंड|सेकेंड|minute|min|मिनट|hour|hr|घंटे|घंटा|ghante|ghanta)").find(x) ?: return null
        val n = m.groupValues[1].toLong(); val u = m.groupValues[2]
        return when { u.startsWith("s") || u.startsWith("से") -> n; u.startsWith("m") || u.startsWith("मि") -> n * 60; else -> n * 3600 }
    }

    private fun fmtDur(s: Long): String = if (s >= 3600) "${s / 3600} " + t("घंटे", "hours") else if (s >= 60) "${s / 60} " + t("मिनट", "minutes") else "$s " + t("सेकंड", "seconds")

    private fun dnd(on: Boolean, x: String = "") {
        if (!setDndRaw(on)) { speak(t("DND की permission नहीं मिली। ऐप में DND access दो।", "Do not disturb access is missing.")); return }
        val d = if (on) duration(x) else null
        prefs.put("dnd_until", if (d != null) (System.currentTimeMillis() + d * 1000).toString() else "0")
        speak(if (!on) t("डू नॉट डिस्टर्ब बंद कर दिया।", "Do not disturb is off.")
        else if (d != null) t("${fmtDur(d)} के लिए डू नॉट डिस्टर्ब चालू।", "Do not disturb on for ${fmtDur(d)}.")
        else t("डू नॉट डिस्टर्ब चालू कर दिया।", "Do not disturb is on."))
    }

    private fun ringer(mode: Int, hi: String, en: String) {
        try {
            if (mode == AudioManager.RINGER_MODE_SILENT && !nmgr.isNotificationPolicyAccessGranted) {
                am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                speak(t("साइलेंट के लिए DND access चाहिए, अभी वाइब्रेट पर कर दिया।", "I need Do not disturb access for silent. Set to vibrate.")); return
            }
            am.ringerMode = mode
            speak(t(hi, en))
        } catch (e: SecurityException) { speak(t("फोन ने मना कर दिया, DND access दो।", "Phone refused. Give Do not disturb access.")) }
    }

    private fun mode(m: String) {
        try {
            when (m) {
                "sleep" -> { setDndRaw(true); prefs.putB("autosms", false) }
                "study" -> { setDndRaw(true); prefs.putB("autosms", true); prefs.put("sms_active", prefs.g("sms_study")) }
                "game" -> am.ringerMode = AudioManager.RINGER_MODE_VIBRATE
                "meet" -> { am.ringerMode = AudioManager.RINGER_MODE_VIBRATE; prefs.putB("autosms", true); prefs.put("sms_active", prefs.g("sms_meet")) }
                "drive" -> { prefs.putB("autosms", true); prefs.put("sms_active", prefs.g("sms_drive")); prefs.putB("readmsg", true); prefs.putB("boost", true) }
                else -> { setDndRaw(false); am.ringerMode = AudioManager.RINGER_MODE_NORMAL; prefs.putB("autosms", false); prefs.put("sms_active", ""); prefs.putB("readmsg", false) }
            }
        } catch (e: SecurityException) {}
        val (hi, en) = when (m) {
            "sleep" -> "स्लीप" to "Sleep"; "study" -> "स्टडी" to "Study"; "game" -> "गेमिंग" to "Gaming"
            "meet" -> "मीटिंग" to "Meeting"; "drive" -> "ड्राइविंग" to "Driving"; else -> "नॉर्मल" to "Normal"
        }
        speak(t("$hi मोड चालू।", "$en mode on."))
    }

    private fun torch(on: Boolean) {
        try {
            val cm = getSystemService(CameraManager::class.java)
            val id = cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
            if (id == null) { speak(t("इस फोन में टॉर्च नहीं मिली।", "No flashlight found.")); return }
            cm.setTorchMode(id, on); torchOn = on
            speak(if (on) t("टॉर्च चालू।", "Torch on.") else t("टॉर्च बंद।", "Torch off."))
        } catch (e: Exception) { prefs.put("lasterr", "torch: " + e.message) }
    }

    private fun volume(up: Boolean) {
        repeat(2) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI) }
        speak(if (up) t("आवाज बढ़ा दी।", "Volume up.") else t("आवाज कम कर दी।", "Volume down."))
    }

    private fun mediaKey(code: Int) {
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)); am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }

    private val alias = listOf("व्हाट्सएप" to "whatsapp", "व्हाट्सऐप" to "whatsapp", "यूट्यूब" to "youtube", "इंस्टाग्राम" to "instagram",
        "कैमरा" to "camera", "क्रोम" to "chrome", "मैप्स" to "maps", "सेटिंग्स" to "settings", "सेटिंग" to "settings", "गैलरी" to "gallery",
        "फोटो" to "photos", "स्पॉटिफाई" to "spotify", "फेसबुक" to "facebook", "टेलीग्राम" to "telegram", "जीमेल" to "gmail", "कैलकुलेटर" to "calculator")

    private fun openApp(x: String) {
        var q = x.lowercase()
        for ((a, b) in alias) q = q.replace(a, b)
        val pm = packageManager
        val li = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val hit = li.firstOrNull { val l = it.loadLabel(pm).toString().lowercase(); l.length >= 3 && q.contains(l) }
        val launch = hit?.let { pm.getLaunchIntentForPackage(it.activityInfo.packageName) }
        if (launch == null) { speak(t("ऐप नहीं मिला।", "App not found.")); return }
        try { startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); speak(t("खोल रही हूँ।", "Opening it.")) }
        catch (e: Exception) { prefs.put("lasterr", "app open: " + e.message) }
    }

    private fun setTimer(x: String) {
        val d = duration(x)
        if (d == null) { speak(t("कितने मिनट का टाइमर? जैसे 10 मिनट का टाइमर बोलो।", "For how long? Say, ten minute timer.")); return }
        try {
            startActivity(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, d.toInt())
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true).putExtra(AlarmClock.EXTRA_MESSAGE, "Mimiko").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            speak(t("${fmtDur(d)} का टाइमर लगा दिया।", "Timer set for ${fmtDur(d)}."))
        } catch (e: Exception) { prefs.put("lasterr", "timer: " + e.message) }
    }

    private fun setAlarm(x: String) {
        val m = Regex("(\\d{1,2})(?::(\\d{2}))?").find(x)
        if (m == null) { speak(t("कितने बजे का अलार्म? जैसे 6 बजे का अलार्म बोलो।", "What time? Say, alarm at six.")); return }
        var h = m.groupValues[1].toInt(); val mi = m.groupValues[2].ifEmpty { "0" }.toInt()
        val pmWord = listOf("pm", "शाम", "रात", "evening", "night", "दोपहर", "afternoon").any { x.contains(it) }
        if (pmWord && h < 12) h += 12
        if (h > 23) return
        try {
            startActivity(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, h).putExtra(AlarmClock.EXTRA_MINUTES, mi)
                .putExtra(AlarmClock.EXTRA_MESSAGE, "Mimiko").putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            speak(t("$h बजकर $mi मिनट का अलार्म लगा दिया।", "Alarm set for $h:${"%02d".format(mi)}."))
        } catch (e: Exception) { prefs.put("lasterr", "alarm: " + e.message) }
    }

    private fun findOn() {
        try {
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
            val r = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
            r.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            if (Build.VERSION.SDK_INT >= 28) r.isLooping = true
            r.play(); finder = r
            val pi = PendingIntent.getService(this, 6, Intent(this, CallService::class.java).setAction(ACT_FINDSTOP), PendingIntent.FLAG_IMMUTABLE)
            nmgr.notify(4, Notification.Builder(this, "info").setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
                .setContentTitle("Mimiko: phone yahan hai!").setContentIntent(pi).setAutoCancel(true)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Band karo", pi).build())
            main.postDelayed({ findOff() }, 60000)
        } catch (e: Exception) { prefs.put("lasterr", "find: " + e.message) }
    }

    private fun findOff() {
        try { finder?.stop() } catch (e: Exception) {}
        finder = null; nmgr.cancel(4)
    }

    private fun nameFrom(x: String, vararg lists: String): String {
        var s = " " + x.lowercase() + " "
        for (w in prefs.g("wake_words").split(",")) if (w.isNotBlank()) s = s.replace(w.trim().lowercase(), " ")
        for (l in lists) for (w in l.split(",")) if (w.isNotBlank()) s = s.replace(w.trim().lowercase(), " ")
        for (w in listOf(" ko ", " को ", " ke ", " के ", " to ", " please ")) s = s.replace(w, " ")
        return s.replace(Regex("\\s+"), " ").trim()
    }

    private fun dial(num: String) {
        val u = Uri.parse("tel:" + Uri.encode(num))
        try { startActivity(Intent(if (granted(Manifest.permission.CALL_PHONE)) Intent.ACTION_CALL else Intent.ACTION_DIAL, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Exception) { prefs.put("lasterr", "dial: " + e.message) }
    }

    private fun callByName(x: String) {
        val name = nameFrom(x, prefs.g("cmd_call"))
        val n = numberOf(name)
        if (n == null) { speak(t("$name का नंबर नहीं मिला।", "Could not find a number for $name.")); return }
        speak(t("$name को कॉल लगा रही हूँ।", "Calling $name.")); dial(n)
    }

    private fun smsByVoice(x: String) {
        val kw = kwOf(x, prefs.g("cmd_sms"))
        val idx = if (kw != null) x.indexOf(kw) else -1
        val name = if (idx >= 0) nameFrom(x.substring(0, idx)) else ""
        val msg = if (idx >= 0) x.substring(idx + kw!!.length).trim() else ""
        if (name.isBlank() || msg.isBlank()) { speak(t("किसे और क्या मैसेज भेजना है? पूरा बोलो, जैसे राहुल को मैसेज भेजो घर आ रहा हूँ।", "Say it fully: message Rahul, I am coming home.")); return }
        val n = numberOf(name)
        if (n == null) { speak(t("$name का नंबर नहीं मिला।", "Could not find $name.")); return }
        if (sendSms(n, msg)) speak(t("$name को मैसेज भेज दिया: $msg", "Message sent to $name: $msg"))
        else speak(t("मैसेज नहीं गया, SMS permission देखो।", "Message failed. Check SMS permission."))
    }

    private fun callBack() {
        val n = lastMissedNum
        if (n == null) { speak(t("कोई मिस्ड कॉल नहीं है।", "There is no missed call.")); return }
        speak(t("वापस कॉल लगा रही हूँ।", "Calling back.")); dial(n)
    }

    private fun sos() {
        val nums = prefs.g("sos_numbers").split(",").map { it.trim() }.filter { it.isNotBlank() }
        if (nums.isEmpty()) { speak(t("इमरजेंसी नंबर सेट नहीं है। ऐप में डालो।", "No emergency numbers set.")); return }
        var loc = ""
        if (granted(Manifest.permission.ACCESS_FINE_LOCATION)) try {
            val lm = getSystemService(LocationManager::class.java)
            val l = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
                .mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: Exception) { null } }.maxByOrNull { it.time }
            if (l != null) loc = " https://maps.google.com/?q=${l.latitude},${l.longitude}"
        } catch (e: Exception) {}
        val ok = nums.count { sendSms(it, prefs.g("sos_text") + loc) }
        log("SOS bheja ($ok)")
        speak(if (ok > 0) t("इमरजेंसी मैसेज भेज दिया।", "Emergency message sent.") else t("मैसेज नहीं गया, SMS permission देखो।", "Could not send. Check SMS permission."))
    }

    private fun birthdays(): List<String> {
        if (!granted(Manifest.permission.READ_CONTACTS)) return listOf()
        val out = ArrayList<String>()
        val c = Calendar.getInstance()
        val md = "%02d-%02d".format(c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        try {
            contentResolver.query(ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data.DISPLAY_NAME, ContactsContract.CommonDataKinds.Event.START_DATE),
                ContactsContract.Data.MIMETYPE + "=? AND " + ContactsContract.CommonDataKinds.Event.TYPE + "=?",
                arrayOf(ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE, ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY.toString()), null)?.use { cur ->
                while (cur.moveToNext()) { val d = cur.getString(1) ?: continue; if (d.endsWith(md)) out.add(cur.getString(0) ?: "") }
            }
        } catch (e: Exception) {}
        return out
    }

    private fun events(): List<String> {
        if (!granted(Manifest.permission.READ_CALENDAR)) return listOf()
        val out = ArrayList<String>()
        try {
            val s = Calendar.getInstance(); s.set(Calendar.HOUR_OF_DAY, 0); s.set(Calendar.MINUTE, 0)
            val b = s.timeInMillis
            val u = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(u, b); ContentUris.appendId(u, b + 86400000L)
            contentResolver.query(u.build(), arrayOf(CalendarContract.Instances.TITLE), null, null, CalendarContract.Instances.BEGIN + " ASC")?.use {
                while (it.moveToNext() && out.size < 3) out.add(it.getString(0) ?: "")
            }
        } catch (e: Exception) {}
        return out
    }

    private fun battery(): Int = try { getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) } catch (e: Exception) { -1 }

    private fun briefing() {
        val tm = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
        val ev = events(); val bd = birthdays()
        var s = t("नमस्ते ${prefs.g("owner")}। अभी $tm हुए हैं। बैटरी ${battery()} प्रतिशत है।", "Hello ${prefs.g("owner")}. It is $tm. Battery is ${battery()} percent.")
        s += if (ev.isEmpty()) " " + t("आज कैलेंडर में कुछ नहीं है।", "Nothing on your calendar today.")
        else " " + t("आज के कार्यक्रम: ", "Today: ") + ev.joinToString(", ")
        if (bd.isNotEmpty()) s += " " + t("आज ${bd.joinToString(" और ")} का जन्मदिन है।", "Birthday today: ${bd.joinToString(" and ")}.")
        speak(s)
    }

    private fun poll() {
        val until = prefs.g("dnd_until").toLongOrNull() ?: 0L
        if (until > 0 && System.currentTimeMillis() >= until) { prefs.put("dnd_until", "0"); setDndRaw(false) }
        val c = Calendar.getInstance()
        if (prefs.b("sch_on")) {
            fun mins(s: String): Int { val p = s.split(":"); return (p.getOrNull(0)?.trim()?.toIntOrNull() ?: 0) * 60 + (p.getOrNull(1)?.trim()?.toIntOrNull() ?: 0) }
            val now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
            val a = mins(prefs.g("sch_from")); val b = mins(prefs.g("sch_to"))
            val inWin = if (a <= b) now in a until b else (now >= a || now < b)
            if (inWin && !prefs.b("sch_applied")) { prefs.putB("sch_applied", true); setDndRaw(true) }
            else if (!inWin && prefs.b("sch_applied")) { prefs.putB("sch_applied", false); setDndRaw(false) }
        }
        val day = SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date())
        if (c.get(Calendar.HOUR_OF_DAY) >= 9 && prefs.g("bday_day") != day) {
            prefs.put("bday_day", day)
            val bd = birthdays()
            if (bd.isNotEmpty()) nmgr.notify(7, Notification.Builder(this, "info").setSmallIcon(android.R.drawable.btn_star_big_on)
                .setContentTitle("🎂 Mimiko").setContentText(t("आज ${bd.joinToString(", ")} का जन्मदिन है!", "Birthday today: ${bd.joinToString(", ")}")).build())
        }
    }

    // ---------- commands ----------
    private fun command(x: String, force: Boolean = false, safeOnly: Boolean = false): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastCmd < 2500) return false
        val busy = ringing || inCall
        val wk = has(x, prefs.g("wake_words"))
        if (!safeOnly && !force && (runShortcut(x) || runRoutine(x))) { lastCmd = now; prefs.bump(); return true }
        fun c(k: String) = has(x, prefs.g(k))
        fun r(k: String) = !safeOnly && has(x, prefs.g(k))
        val ok: Boolean = when {
            finder != null && c("cmd_find_stop") -> { findOff(); speak(t("ठीक है, बंद कर दिया।", "Okay, stopped.")); true }
            c("cmd_autocut_off") -> { prefs.putB("autocut", false); speak(t("ठीक है, ऑटो कट बंद।", "Auto cut is off.")); true }
            c("cmd_autocut_on") -> { prefs.putB("autocut", true); speak(t("ऑटो कट चालू। अब हर कॉल अपने आप कटेगी।", "Auto cut is on. Every call will be declined.")); true }
            c("cmd_dnd_off") -> { dnd(false); true }
            c("cmd_dnd_on") -> { dnd(true, x); true }
            c("cmd_mode_normal") -> { mode("normal"); true }
            c("cmd_mode_sleep") -> { mode("sleep"); true }
            c("cmd_mode_study") -> { mode("study"); true }
            c("cmd_mode_game") -> { mode("game"); true }
            c("cmd_mode_meet") -> { mode("meet"); true }
            c("cmd_mode_drive") -> { mode("drive"); true }
            c("cmd_torch_off") -> { torch(false); true }
            c("cmd_torch_on") -> { torch(true); true }
            c("cmd_vol_down") -> { volume(false); true }
            c("cmd_vol_up") -> { volume(true); true }
            c("cmd_next") -> { mediaKey(KeyEvent.KEYCODE_MEDIA_NEXT); true }
            c("cmd_prev") -> { mediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS); true }
            r("cmd_music") -> { mediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE); true }
            r("cmd_timer") -> { setTimer(x); true }
            r("cmd_alarm") -> { setAlarm(x); true }
            r("cmd_notif") -> { acc()?.let { it.notifications(); okSay() }; true }
            r("cmd_back") -> { acc()?.let { it.back(); okSay() }; true }
            r("cmd_home") -> { acc()?.let { it.home(); okSay() }; true }
            r("cmd_recents") -> { acc()?.let { it.recents(); okSay() }; true }
            r("cmd_screenshot") -> { acc()?.let { it.screenshot(); okSay() }; true }
            r("cmd_scroll_down") -> { acc()?.let { it.scroll(true); okSay() }; true }
            r("cmd_scroll_up") -> { acc()?.let { it.scroll(false); okSay() }; true }
            r("cmd_click") -> {
                val q = cleanQ(nameFrom(x, prefs.g("cmd_click")))
                acc()?.let { speak(if (it.clickText(q)) t("क्लिक कर दिया।", "Clicked.") else t("$q नहीं मिला।", "Could not find $q.")) }
                true
            }
            r("cmd_type") -> {
                val kw = kwOf(x, prefs.g("cmd_type"))
                val q = if (kw != null) x.substring(x.indexOf(kw) + kw.length).trim() else ""
                acc()?.let { speak(if (q.isNotBlank() && it.typeText(q)) t("लिख दिया।", "Typed.") else t("कोई टेक्स्ट बॉक्स चुना नहीं है।", "No text box is selected.")) }
                true
            }
            r("cmd_open") -> { openApp(x); true }
            c("cmd_vibrate") -> { ringer(AudioManager.RINGER_MODE_VIBRATE, "फोन वाइब्रेट पर कर दिया।", "Phone set to vibrate."); true }
            r("cmd_silent") -> { ringer(AudioManager.RINGER_MODE_SILENT, "फोन साइलेंट कर दिया।", "Phone is silent now."); true }
            r("cmd_normal") -> { ringer(AudioManager.RINGER_MODE_NORMAL, "रिंग चालू कर दी।", "Ringer is back on."); true }
            inCall && c("cmd_speaker_off") -> { try { am.isSpeakerphoneOn = false } catch (e: Exception) {}; speak(t("स्पीकर बंद।", "Speaker off.")); true }
            inCall && c("cmd_speaker_on") -> { try { am.isSpeakerphoneOn = true } catch (e: Exception) {}; speak(t("स्पीकर चालू।", "Speaker on.")); true }
            inCall && c("cmd_mic_unmute") -> { try { am.isMicrophoneMute = false } catch (e: Exception) {}; speak(t("माइक चालू।", "Mic is on.")); true }
            inCall && c("cmd_mic_mute") -> { try { am.isMicrophoneMute = true } catch (e: Exception) {}; speak(t("माइक म्यूट।", "Mic muted.")); true }
            r("cmd_time") -> {
                val tm = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
                speak(t("अभी $tm हुए हैं।", "It is $tm.")); true
            }
            r("cmd_battery") -> { val b = battery(); speak(t("बैटरी $b प्रतिशत है।", "Battery is at $b percent.")); true }
            r("cmd_briefing") -> { briefing(); true }
            r("cmd_birthday") -> {
                val bd = birthdays()
                speak(if (bd.isEmpty()) t("आज किसी का जन्मदिन नहीं है।", "No birthdays today.") else t("आज ${bd.joinToString(" और ")} का जन्मदिन है।", "Birthday today: ${bd.joinToString(" and ")}.")); true
            }
            r("cmd_repeat") -> { speak(lastSpoken); true }
            r("cmd_find") -> { findOn(); true }
            r("cmd_notes_read") -> {
                val n = prefs.notes().takeLast(5)
                speak(if (n.isEmpty()) t("कोई नोट नहीं है।", "You have no notes.") else t("तुम्हारे नोट्स: ", "Your notes: ") + n.joinToString(". ")); true
            }
            r("cmd_note") -> {
                val kw = kwOf(x, prefs.g("cmd_note"))
                val txt = if (kw != null) x.substring(x.indexOf(kw) + kw.length).trim() else ""
                if (txt.isBlank()) speak(t("क्या नोट करूँ?", "What should I note?")) else { prefs.addNote(txt); speak(t("नोट कर लिया।", "Noted.")) }
                true
            }
            r("cmd_callback") -> { callBack(); true }
            r("cmd_reply") -> { replyByVoice(x); true }
            r("cmd_sms") -> { smsByVoice(x); true }
            r("cmd_call") -> { callByName(x); true }
            wk && c("cmd_sos") -> { sos(); true }
            busy && c("cut") -> { cutCall(); true }
            ringing && c("ans") -> { answerCall(); true }
            else -> false
        }
        if (ok) { lastCmd = now; prefs.bump() }
        return ok
    }

    private fun handle(l: List<String>, isFinal: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (speaking || now < deafUntil || now - lastCmd < 2500) return
        val busy = ringing || inCall
        var wakeText: String? = null
        for (s in l) {
            val x = s.lowercase()
            val wake = has(x, prefs.g("wake_words"))
            if (wake && wakeText == null) wakeText = x
            if (!busy && !wake && !prefs.b("wakefree")) continue
            if (busy && prefs.b("wake") && !wake) continue
            if (command(x, false, !busy && !wake)) { ChatBus.add("u", x); return }
        }
        if (isFinal && wakeText != null && !busy) { lastCmd = now; routeFree(wakeText) }
    }

    private fun okSay() { speak(t("ठीक है।", "Okay.")) }

    private fun cleanQ(q: String): String =
        q.split(" ").filter { it !in setOf("par", "pe", "on", "the", "पर", "पे", "को", "ko") }.joinToString(" ").trim()

    private fun acc(): MimikoAccess? {
        val a = MimikoAccess.inst
        if (a == null) speak(t("Control access चालू नहीं है। ऐप में Accessibility चालू करो।", "Control access is off. Turn on Accessibility in the app."))
        return a
    }

    // ---------- shortcuts, routines, reply, AI ----------
    private fun runShortcut(x: String): Boolean {
        for (ln in prefs.g("shortcuts").lines()) {
            val s = ln.trim()
            if (s.isEmpty() || s.startsWith("#")) continue
            val i = s.indexOf('=')
            if (i <= 0) continue
            val phrase = s.substring(0, i).trim()
            if (phrase.isNotEmpty() && has(x, phrase)) { doAction(s.substring(i + 1).trim()); return true }
        }
        return false
    }

    private fun doAction(a: String) {
        val i = a.indexOf(':')
        val k = if (i > 0) a.substring(0, i).trim().lowercase() else ""
        val v = if (i > 0) a.substring(i + 1).trim() else a
        when (k) {
            "open" -> openApp(v)
            "call" -> {
                val n = if (v.any { it.isLetter() }) numberOf(v) else v
                if (n != null) { speak(t("$v को कॉल लगा रही हूँ।", "Calling $v.")); dial(n) } else speak(t("नंबर नहीं मिला।", "Number not found."))
            }
            "sms" -> {
                val j = v.indexOf(':')
                if (j > 0) {
                    val who = v.substring(0, j).trim()
                    val n = if (who.any { it.isLetter() }) numberOf(who) else who
                    if (n != null && sendSms(n, v.substring(j + 1).trim())) speak(t("मैसेज भेज दिया।", "Message sent.")) else speak(t("मैसेज नहीं गया।", "Message failed."))
                }
            }
            "url" -> try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(v)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); speak(t("ठीक है।", "Okay."))
            } catch (e: Exception) { prefs.put("lasterr", "url: " + e.message) }
            "say" -> speak(v)
            "cmd" -> command(v.lowercase(), true, false)
            else -> speak(a)
        }
    }

    private fun runRoutine(x: String): Boolean {
        for (ln in prefs.g("routines").lines()) {
            val s = ln.trim()
            if (s.isEmpty() || s.startsWith("#")) continue
            val i = s.indexOf('=')
            if (i <= 0) continue
            if (has(x, s.substring(0, i).trim())) {
                runSteps(s.substring(i + 1).split(";").map { it.trim() }.filter { it.isNotEmpty() }, 0)
                return true
            }
        }
        return false
    }

    private fun runSteps(st: List<String>, i: Int) {
        if (i >= st.size) return
        val s = st[i]
        if (s.startsWith("say ", true)) speak(s.substring(4)) else command(s.lowercase(), true, false)
        main.postDelayed({ runSteps(st, i + 1) }, 3000)
    }

    private fun replyByVoice(x: String) {
        val kw = kwOf(x, prefs.g("cmd_reply"))
        val txt = if (kw != null) x.substring(x.indexOf(kw) + kw.length).trim() else ""
        if (txt.isBlank()) { speak(t("क्या जवाब भेजूँ?", "What should I reply?")); return }
        if (NotifService.reply(this, txt)) speak(t("जवाब भेज दिया: $txt", "Reply sent: $txt"))
        else speak(t("कोई मैसेज नहीं मिला जिसका जवाब दूँ।", "No message to reply to."))
    }

    private fun routeFree(text: String) {
        val q = nameFrom(text)
        ChatBus.add("u", text)
        if (q.length < 3) { speak(t("जी " + prefs.g("owner") + ", बोलिए।", "Yes, " + prefs.g("owner") + "?")); return }
        if (!prefs.b("ai") || prefs.g("ai_key").isBlank()) {
            speak(t("मुझे ये समझ नहीं आया। कमांड दोबारा बोलो।", "I did not get that. Please say it again.")); return
        }
        askAi(q)
    }

    private fun askAi(q: String) {
        if (!prefs.b("ai") || prefs.g("ai_key").isBlank()) { speak(t("मुझे ये समझ नहीं आया।", "I did not get that.")); return }
        AiBrain.ask(prefs, q, Prefs.persona(curMood()).title) { ans, err ->
            main.post {
                if (ans == null) { prefs.put("lasterr", err ?: "AI fail"); speak(t("AI से जवाब नहीं आया, इंटरनेट और key देखो।", "No AI reply. Check internet and key.")) }
                else aiReply(ans)
            }
        }
    }

    private fun aiReply(a: String) {
        if (a.startsWith("CMD:", true)) {
            val ph = a.substring(4).trim().lowercase()
            if (has(ph, prefs.g("cmd_sms")) || has(ph, prefs.g("cmd_sos"))) {
                speak(t("मैसेज भेजने के लिए सीधे बोलो: नाम को मैसेज भेजो।", "For messages, say it directly: message name ...")); return
            }
            if (!command(ph, true, false)) speak(t("ये मैं नहीं कर पाई।", "I could not do that."))
        } else speak(a)
    }

    // ---------- voice in ----------
    private val listener = object : RecognitionListener {
        override fun onResults(b: Bundle?) {
            val l = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            if (l != null && l.isNotEmpty()) { prefs.put("lastheard", l[0]); prefs.addHeard(l[0]); if (prefs.g("lasterr").startsWith("Mic")) prefs.put("lasterr", ""); handle(l, true) }
            again(300)
        }
        override fun onPartialResults(b: Bundle?) {
            val l = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            if (l != null && l.isNotEmpty()) handle(l, false)
        }
        override fun onError(e: Int) {
            if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { prefs.put("lasterr", "Mic permission nahi"); return }
            val benign = e == SpeechRecognizer.ERROR_NO_MATCH || e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            if (!benign) prefs.put("lasterr", "Mic/STT error code $e")
            if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || e == SpeechRecognizer.ERROR_CLIENT) {
                try { sr?.destroy() } catch (x: Exception) {}
                sr = null; again(1500)
            } else again(if (benign) 300 else 1500)
        }
        override fun onReadyForSpeech(p: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(v: Float) {}
        override fun onBufferReceived(b: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(t: Int, p: Bundle?) {}
    }

    private fun again(ms: Long) { if (active()) main.postDelayed({ startListen() }, ms) }

    private fun startListen() {
        if (!active() || speaking || !granted(Manifest.permission.RECORD_AUDIO)) return
        if (prefs.b("vosk") && VoskEngine.ready(this, prefs.g("lang"))) {
            main.post {
                val okv = VoskEngine.start(this, prefs.g("lang")) { txt, fin ->
                    main.post {
                        if (fin) { prefs.put("lastheard", txt); prefs.addHeard(txt) }
                        handle(listOf(txt), fin)
                    }
                }
                if (!okv) prefs.put("lasterr", VoskEngine.status)
            }
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { prefs.put("lasterr", "Speech service nahi mili (Google app update karo)"); return }
        main.post {
            try {
                val old = sr
                val r: SpeechRecognizer = if (old == null) {
                    val n = SpeechRecognizer.createSpeechRecognizer(this)
                    n.setRecognitionListener(listener); sr = n; n
                } else { old.cancel(); old }
                r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.g("lang"))
                    .putExtra("android.speech.extra.ADDITIONAL_LANGUAGES", prefs.g("lang2").split(",").map { it.trim() }.filter { it.isNotBlank() }.toTypedArray())
                    .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 8)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, prefs.b("offline"))
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L))
            } catch (e: Exception) { prefs.put("lasterr", "STT start: " + e.message); sr = null }
        }
    }

    private fun stopListen() { main.post { try { sr?.cancel() } catch (e: Exception) {}; VoskEngine.pause() } }
}
