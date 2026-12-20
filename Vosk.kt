package com.mimiko.app

import android.content.Context
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.SpeechService
import org.vosk.android.RecognitionListener as VoskListener
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

object VoskEngine {
    @Volatile var status = ""
    private var model: Model? = null
    private var modelKey = ""
    private var service: SpeechService? = null

    fun key(lang: String): String = if (lang.startsWith("hi")) "hi" else "en"
    private fun url(k: String): String =
        if (k == "hi") "https://alphacephei.com/vosk/models/vosk-model-small-hi-0.22.zip"
        else "https://alphacephei.com/vosk/models/vosk-model-small-en-in-0.4.zip"
    private fun dir(ctx: Context, k: String) = File(ctx.filesDir, "vosk_$k")
    fun ready(ctx: Context, lang: String): Boolean = File(dir(ctx, key(lang)), "ready").exists()
    private fun modelDir(ctx: Context, k: String): File? = dir(ctx, k).listFiles()?.firstOrNull { it.isDirectory }

    fun download(ctx: Context, lang: String) {
        val k = key(lang)
        if (status.startsWith("Download") || status.startsWith("Unzip")) return
        Thread {
            try {
                status = "Download shuru..."
                val d = dir(ctx, k); d.deleteRecursively(); d.mkdirs()
                val c = URL(url(k)).openConnection() as HttpURLConnection
                c.connectTimeout = 20000; c.readTimeout = 30000
                val total = c.contentLength
                val zip = File(ctx.cacheDir, "vosk_$k.zip")
                c.inputStream.use { inp ->
                    zip.outputStream().use { out ->
                        val buf = ByteArray(65536); var done = 0L; var last = 0L
                        while (true) {
                            val n = inp.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n); done += n
                            if (done - last > 1000000) {
                                last = done
                                status = "Download: " + (done / 1000000) + " MB" + (if (total > 0) " / " + (total / 1000000) + " MB" else "")
                            }
                        }
                    }
                }
                status = "Unzip ho raha hai..."
                ZipInputStream(zip.inputStream()).use { zis ->
                    var e = zis.nextEntry
                    while (e != null) {
                        val f = File(d, e.name)
                        if (!f.canonicalPath.startsWith(d.canonicalPath)) throw Exception("bad zip")
                        if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { zis.copyTo(it) } }
                        e = zis.nextEntry
                    }
                }
                zip.delete()
                File(d, "ready").writeText("ok")
                status = "Ready ✅ offline model taiyar hai"
            } catch (e: Exception) { status = "Download fail: " + e.message }
        }.start()
    }

    private fun text(h: String?, k: String): String? {
        if (h == null) return null
        return try { JSONObject(h).optString(k).takeIf { it.isNotBlank() } } catch (e: Exception) { null }
    }

    fun start(ctx: Context, lang: String, onText: (String, Boolean) -> Unit): Boolean {
        try {
            val k = key(lang)
            if (!ready(ctx, lang)) return false
            if (model == null || modelKey != k) {
                try { service?.shutdown() } catch (e: Exception) {}
                service = null
                val md = modelDir(ctx, k) ?: return false
                model = Model(md.absolutePath); modelKey = k
            }
            val sv = service
            if (sv == null) {
                val m = model ?: return false
                val rec = Recognizer(m, 16000.0f)
                val ss = SpeechService(rec, 16000.0f)
                ss.startListening(object : VoskListener {
                    override fun onPartialResult(h: String?) { text(h, "partial")?.let { onText(it, false) } }
                    override fun onResult(h: String?) { text(h, "text")?.let { onText(it, true) } }
                    override fun onFinalResult(h: String?) { text(h, "text")?.let { onText(it, true) } }
                    override fun onError(e: Exception?) { status = "Vosk error: " + e?.message }
                    override fun onTimeout() {}
                })
                service = ss
            } else sv.setPause(false)
            return true
        } catch (e: Exception) { status = "Vosk start fail: " + e.message; return false }
    }

    fun pause() { try { service?.setPause(true) } catch (e: Exception) {} }
    fun stop() { try { service?.shutdown() } catch (e: Exception) {}; service = null }
}
