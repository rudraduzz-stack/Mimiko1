package com.mimiko.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object ChatBus {
    val msgs = ArrayList<Pair<String, String>>()
    var onChange: (() -> Unit)? = null
    fun add(who: String, text: String) {
        synchronized(msgs) { msgs.add(who to text); while (msgs.size > 60) msgs.removeAt(0) }
        onChange?.invoke()
    }
}

object AiBrain {
    private val hist = ArrayList<Pair<String, String>>()
    @Volatile private var busy = false

    fun clear() { hist.clear() }

    fun ask(p: Prefs, user: String, persona: String, cb: (String?, String?) -> Unit) {
        val key = p.g("ai_key").trim()
        if (key.isEmpty()) { cb(null, "AI key nahi hai"); return }
        if (busy) { cb(null, "AI abhi busy hai"); return }
        busy = true
        Thread {
            var ans: String? = null
            var err: String? = null
            try {
                hist.add("user" to user)
                while (hist.size > 8) hist.removeAt(0)
                while (hist.isNotEmpty() && hist[0].first != "user") hist.removeAt(0)
                val msgs = JSONArray()
                for (h in hist) msgs.put(JSONObject().put("role", h.first).put("content", h.second))
                val sys = "You are " + p.g("name") + ", a cute anime-style voice assistant living inside " + p.g("owner") + "'s phone. " +
                    "Current personality: " + persona + ". Reply in the same language the user speaks (Hindi in Devanagari, Hinglish, or English). " +
                    "Keep it to one or two short spoken sentences. No markdown, no emojis, no lists. " +
                    "If the user wants a phone action, reply with exactly one line starting with CMD: followed by one phrase from this list " +
                    "(fill in numbers or names): torch on, torch off, dnd on, dnd off, 1 hour dnd on, silent, vibrate, ring on, volume up, volume down, " +
                    "battery, time batao, 10 minute timer, alarm 6:30 am, open whatsapp, call karo Rahul, music play, next song, auto cut on, auto cut off, " +
                    "find my phone, sleep mode, study mode, meeting mode, driving mode, normal mode, notes padho, note likho <text>, briefing. " +
                    "Never invent other actions. Otherwise just answer normally."
                val body = JSONObject().put("model", p.g("ai_model")).put("max_tokens", 300).put("system", sys).put("messages", msgs)
                val c = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.connectTimeout = 15000; c.readTimeout = 30000; c.doOutput = true
                c.setRequestProperty("content-type", "application/json")
                c.setRequestProperty("x-api-key", key)
                c.setRequestProperty("anthropic-version", "2023-06-01")
                c.outputStream.use { it.write(body.toString().toByteArray()) }
                val code = c.responseCode
                val txt = (if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().use { it.readText() }
                if (code in 200..299) {
                    val out: String = JSONObject(txt).getJSONArray("content").getJSONObject(0).getString("text").trim()
                    ans = out
                    hist.add("assistant" to out)
                } else {
                    hist.removeAt(hist.size - 1)
                    err = "AI error $code"
                }
            } catch (e: Exception) {
                if (hist.isNotEmpty() && hist.last().first == "user") hist.removeAt(hist.size - 1)
                err = "AI: " + e.message
            }
            busy = false
            cb(ans, err)
        }.start()
    }
}
