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

    private class HttpRes(val code: Int, val body: String)

    private fun http(url: String, method: String, headers: Map<String, String>, body: String?): HttpRes {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = method; c.connectTimeout = 15000; c.readTimeout = 40000
        for ((k, v) in headers) c.setRequestProperty(k, v)
        if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray()) } }
        val code = c.responseCode
        val s = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
        return HttpRes(code, s)
    }

    private fun system(p: Prefs, persona: String): String =
        "You are " + p.g("name") + ", a cute anime-style voice assistant living inside " + p.g("owner") + "'s phone. " +
            "Current personality: " + persona + ". Reply in the same language the user speaks (Hindi in Devanagari, Hinglish, or English). " +
            "Keep it to one or two short spoken sentences. No markdown, no emojis, no lists. " +
            "If the user wants a phone action, reply with exactly one line starting with CMD: followed by one phrase from this list " +
            "(fill in numbers or names): torch on, torch off, dnd on, dnd off, 1 hour dnd on, silent, vibrate, ring on, volume up, volume down, " +
            "battery, time batao, 10 minute timer, alarm 6:30 am, open whatsapp, call karo Rahul, music play, next song, auto cut on, auto cut off, " +
            "find my phone, sleep mode, study mode, meeting mode, driving mode, normal mode, notes padho, note likho <text>, briefing, " +
            "go back, go home, recent apps, scroll down, scroll up, click on <text>, type <text>, screenshot. " +
            "Never invent other actions. Otherwise just answer normally."

    private fun geminiModel(p: Prefs, key: String, forceList: Boolean): String {
        val m = p.g("ai_model").trim()
        if (!forceList) {
            if (m.isNotEmpty() && !m.startsWith("claude") && !m.startsWith("gpt") && !m.startsWith("llama")) return m
            val auto = p.g("ai_model_auto")
            if (auto.isNotBlank()) return auto
            return "gemini-3.5-flash-lite"
        }
        val r = http("https://generativelanguage.googleapis.com/v1beta/models?pageSize=200", "GET", mapOf("x-goog-api-key" to key), null)
        if (r.code !in 200..299) return "gemini-3.5-flash-lite"
        val arr = JSONObject(r.body).optJSONArray("models") ?: return "gemini-3.5-flash-lite"
        val bad = listOf("image", "tts", "audio", "live", "native", "embed", "vision", "robot", "computer", "transcribe", "omni", "imagen", "veo", "lyria")
        val names = ArrayList<String>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val n = o.optString("name").removePrefix("models/")
            val methods = o.optJSONArray("supportedGenerationMethods")
            var gen = false
            if (methods != null) for (j in 0 until methods.length()) if (methods.getString(j) == "generateContent") gen = true
            if (gen && n.startsWith("gemini") && bad.none { n.contains(it) }) names.add(n)
        }
        names.sortDescending()
        val pick = names.firstOrNull { it.contains("flash-lite") && !it.contains("preview") }
            ?: names.firstOrNull { it.contains("flash-lite") }
            ?: names.firstOrNull { it.contains("flash") }
            ?: "gemini-3.5-flash-lite"
        p.put("ai_model_auto", pick)
        return pick
    }

    private fun gemini(p: Prefs, key: String, sys: String): String {
        var model = geminiModel(p, key, false)
        for (attempt in 0..1) {
            val contents = JSONArray()
            for (h in hist) contents.put(JSONObject().put("role", if (h.first == "user") "user" else "model")
                .put("parts", JSONArray().put(JSONObject().put("text", h.second))))
            val body = JSONObject().put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sys))))
                .put("contents", contents).put("generationConfig", JSONObject().put("maxOutputTokens", 1024))
            val r = http("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent", "POST",
                mapOf("content-type" to "application/json", "x-goog-api-key" to key), body.toString())
            if (r.code in 200..299) {
                val parts = JSONObject(r.body).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                val sb = StringBuilder()
                for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
                val out = sb.toString().trim()
                if (out.isEmpty()) throw Exception("AI ne khali jawab diya")
                return out
            }
            if ((r.code == 404 || r.code == 400) && attempt == 0) { model = geminiModel(p, key, true); continue }
            if (r.code == 429) throw Exception("Gemini ka free limit abhi khatam, thodi der baad try karo")
            if (r.code == 403) throw Exception("Gemini key ya project allowed nahi (403)")
            throw Exception("Gemini error " + r.code)
        }
        throw Exception("Gemini jawab nahi de paya")
    }

    private fun claude(p: Prefs, key: String, sys: String): String {
        val m = p.g("ai_model").trim().let { if (it.startsWith("claude")) it else "claude-haiku-5-5" }
        val msgs = JSONArray()
        for (h in hist) msgs.put(JSONObject().put("role", h.first).put("content", h.second))
        val body = JSONObject().put("model", m).put("max_tokens", 300).put("system", sys).put("messages", msgs)
        val r = http("https://api.anthropic.com/v1/messages", "POST",
            mapOf("content-type" to "application/json", "x-api-key" to key, "anthropic-version" to "2023-06-01"), body.toString())
        if (r.code !in 200..299) throw Exception("Claude error " + r.code)
        return JSONObject(r.body).getJSONArray("content").getJSONObject(0).getString("text").trim()
    }

    private fun openai(p: Prefs, key: String, sys: String): String {
        val m = p.g("ai_model").trim().let { if (it.isEmpty() || it.startsWith("claude") || it.startsWith("gemini")) "llama-3.1-8b-instant" else it }
        val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", sys))
        for (h in hist) msgs.put(JSONObject().put("role", h.first).put("content", h.second))
        val body = JSONObject().put("model", m).put("max_tokens", 300).put("messages", msgs)
        val r = http(p.g("ai_url"), "POST", mapOf("content-type" to "application/json", "Authorization" to "Bearer $key"), body.toString())
        if (r.code !in 200..299) throw Exception("AI error " + r.code)
        return JSONObject(r.body).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
    }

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
                val sys = system(p, persona)
                val out = when (p.g("ai_provider").lowercase()) {
                    "claude" -> claude(p, key, sys)
                    "openai" -> openai(p, key, sys)
                    else -> gemini(p, key, sys)
                }
                ans = out
                hist.add("assistant" to out)
            } catch (e: Exception) {
                if (hist.isNotEmpty() && hist.last().first == "user") hist.removeAt(hist.size - 1)
                err = e.message ?: "AI error"
            }
            busy = false
            cb(ans, err)
        }.start()
    }
}
