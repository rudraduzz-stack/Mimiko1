package com.mimiko.app

import android.content.Context
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

data class Persona(val id: String, val title: String, val emoji: String, val bg: Int, val pitch: String, val rate: String,
                   val tlang: String, val tone: String, val ring: String, val ans: String, val cut: String)

class Pack(val id: String, val title: String, val lang: String, val tlang: String, val cut: String, val ans: String, val wake: String,
           val sweet: List<String>, val angry: List<String>, val cool: List<String>)

class Prefs(c: Context) {
    private val p = c.getSharedPreferences("mimiko", Context.MODE_PRIVATE)
    fun g(k: String): String = p.getString(k, def(k)) ?: def(k)
    fun put(k: String, v: String) = p.edit().putString(k, v).apply()
    fun b(k: String): Boolean = p.getBoolean(k, k in DEFON)
    fun putB(k: String, v: Boolean) = p.edit().putBoolean(k, v).apply()

    fun hist(): List<String> = (p.getString("hist", "") ?: "").split("\n").filter { it.isNotBlank() }.reversed()
    fun addHist(action: String, who: String) {
        val t = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date())
        val l = (p.getString("hist", "") ?: "").split("\n").filter { it.isNotBlank() }.takeLast(99) + "$t  •  $who  •  $action"
        p.edit().putString("hist", l.joinToString("\n")).apply()
    }
    fun addHeard(s: String) {
        val l = g("heardlog").split("\n").filter { it.isNotBlank() }.takeLast(7) + s
        put("heardlog", l.joinToString("\n"))
    }
    fun clearHist() = p.edit().putString("hist", "").apply()

    fun seen(n: String): Boolean = (p.getStringSet("seen", null) ?: setOf<String>()).contains(n)
    fun addSeen(n: String) {
        val s = HashSet<String>(p.getStringSet("seen", null) ?: setOf<String>()); s.add(n)
        p.edit().putStringSet("seen", s).apply()
    }
    fun xp(): Int = p.getInt("xp", 0)
    fun bump() = p.edit().putInt("xp", xp() + 1).apply()
    fun level(): Int = xp() / 25 + 1
    fun notes(): List<String> = g("notes").split("\n").filter { it.isNotBlank() }
    fun addNote(t: String) = put("notes", (notes() + t).takeLast(50).joinToString("\n"))

    fun export(suffix: String? = null): String {
        val o = JSONObject()
        for ((k, v) in p.all) {
            if (k in setOf("hist", "lasterr", "lastheard", "heardlog", "seen", "xp", "notes", "ai_key")) continue
            if (suffix != null && !k.endsWith("_$suffix")) continue
            if (v is String) o.put(k, v) else if (v is Boolean) o.put(k, v)
        }
        return o.toString()
    }

    fun import(s: String): Int {
        val o = JSONObject(s); val e = p.edit(); var n = 0
        for (k in o.keys()) {
            if (k in setOf("hist", "seen", "xp", "ai_key")) continue
            val v = o.get(k)
            if (v is String) { e.putString(k, v); n++ } else if (v is Boolean) { e.putBoolean(k, v); n++ }
        }
        e.apply(); return n
    }

    fun applyPack(id: String) {
        val e = p.edit()
        if (id == "hi") {
            for (per in PERSONAS) for (x in listOf("ring_", "ans_", "cut_", "tlang_")) e.remove(x + per.id)
            for (k in listOf("cut", "ans", "wake_words")) e.remove(k)
            e.putString("lang", "hi-IN")
        } else {
            val pk = PACKS.firstOrNull { it.id == id } ?: return
            e.putString("lang", pk.lang); e.putString("cut", pk.cut); e.putString("ans", pk.ans); e.putString("wake_words", pk.wake)
            for (per in PERSONAS) {
                if (per.id == "jarvis" && id == "en") continue
                val l = when (per.tone) { "sweet" -> pk.sweet; "angry" -> pk.angry; else -> pk.cool }
                e.putString("ring_" + per.id, l[0]); e.putString("ans_" + per.id, l[1]); e.putString("cut_" + per.id, l[2])
                e.putString("tlang_" + per.id, pk.tlang)
            }
        }
        e.apply()
    }

    private fun def(k: String): String {
        DEF[k]?.let { return it }
        val i = k.indexOf('_')
        if (i > 0) {
            val per = PERSONAS.firstOrNull { it.id == k.substring(i + 1) }
            if (per != null) return when (k.substring(0, i)) {
                "ring" -> per.ring; "ans" -> per.ans; "cut" -> per.cut
                "pitch" -> per.pitch; "rate" -> per.rate; "tlang" -> per.tlang
                else -> ""
            }
        }
        return ""
    }

    companion object {
        val DEFON = setOf("boost", "vipdnd", "quiet", "escalate")
        fun persona(id: String): Persona = PERSONAS.firstOrNull { it.id == id } ?: PERSONAS[0]

        val PERSONAS = listOf(
            Persona("pyaari", "Pyaari Mimiko", "👉😊", 0xFF3A1030.toInt(), "1.25", "1.0", "hi-IN", "sweet",
                "{owner}, {caller} का कॉल आ रहा है। उठा लूँ या काट दूँ?\nसुनो ना {owner}, {caller} कॉल कर रहे हैं। बताओ क्या करूँ?",
                "ठीक है, अभी उठाती हूँ।", "ठीक है, काट दिया।"),
            Persona("gussa", "Gussa Mimiko", "😡☝️", 0xFF3B0A12.toInt(), "1.1", "1.15", "hi-IN", "angry",
                "{owner}! {caller} का कॉल बज रहा है, कब से! जल्दी बोलो उठाऊँ या नहीं!\nअरे कहाँ हो {owner}! फोन उठाओ, {caller} का कॉल है!",
                "हाँ हाँ, उठा रही हूँ! अगली बार जल्दी बोलना।", "काट दिया! ऐसे लोगों के कॉल मत उठाओ।"),
            Persona("bindaas", "Bindaas Mimiko", "😎👉", 0xFF10203A.toInt(), "1.15", "1.05", "hi-IN", "cool",
                "ओए {owner}, {caller} का फोन आया है। बोल, उठाऊँ या काट दूँ?",
                "चल, उठा लिया।", "कट कर दिया, टेंशन नहीं लेने का।"),
            Persona("tsundere", "Tsundere girl", "😤💢", 0xFF3A1A24.toInt(), "1.35", "1.1", "hi-IN", "angry",
                "ह्म्फ़! {owner}, {caller} का कॉल आ रहा है। मैं तुम्हारे लिए नहीं बोल रही हूँ, बस उठाना है या नहीं बताओ!",
                "ह्म्फ़, उठा रही हूँ। एहसान मानना!", "कट कर दिया! बेवकूफ़ कहीं के।"),
            Persona("kawaii", "Kawaii idol", "🥰✨", 0xFF2B1650.toInt(), "1.6", "1.1", "hi-IN", "sweet",
                "{owner}-कुन! {caller} का कॉल आ रहा है, कावाई! उठा लूँ क्या?",
                "ठीक है ठीक है, उठा रही हूँ!", "कट कर दिया, पक्का!"),
            Persona("madara", "Madara-style (deep)", "👁️🔥", 0xFF1A0A0F.toInt(), "0.6", "0.85", "hi-IN", "cool",
                "{owner}। {caller} का कॉल आ रहा है। फैसला तुम्हारा है, उठाऊँ या काट दूँ?",
                "ठीक है। कॉल उठा रहा हूँ।", "कॉल खत्म। अब कोई तुम्हें परेशान नहीं करेगा।"),
            Persona("jarvis", "Jarvis-style (English)", "🤖💠", 0xFF08202B.toInt(), "0.85", "1.0", "en-GB", "cool",
                "Sir, {caller} is calling. Shall I answer or decline?", "Answering now, sir.", "Call declined, sir."),
            Persona("shy", "Shy girl (dheemi)", "😳🌸", 0xFF2A1830.toInt(), "1.4", "0.9", "hi-IN", "sweet",
                "अ-अम... {owner}, {caller} का कॉल आ रहा है... उठा लूँ?",
                "ठीक है... उठा रही हूँ।", "का-काट दिया... ठीक है ना?"),
            Persona("ice", "Ice queen (thandi)", "🧊👑", 0xFF0C1E2E.toInt(), "0.95", "0.95", "hi-IN", "cool",
                "{caller} का कॉल है। उठाना है या नहीं? जल्दी बताओ।", "ठीक है।", "कॉल बंद।"),
            Persona("villain", "Villain-style (dark)", "😈🌑", 0xFF14060F.toInt(), "0.5", "0.8", "hi-IN", "cool",
                "हा हा... {caller} का कॉल आ रहा है। उठाओ या काट दो {owner}, फैसला तुम्हारा है।",
                "हम्म... कॉल उठा रहा हूँ।", "कॉल का अंत।")
        )

        val PACKS = listOf(
            Pack("en", "English", "en-IN", "en-IN", "cut,end call,hang up,decline,reject,disconnect", "answer,pick up,receive,accept",
                "mimiko,mimi ko,mimico,meemiko,miko",
                listOf("{owner}, {caller} is calling. Should I pick up or cut it?\nHey {owner}, {caller} is calling you. What should I do?", "Okay, picking up now.", "Okay, call cut."),
                listOf("{owner}! {caller} is calling and you are ignoring it! Pick up or not, decide now!\nHey! Wake up {owner}, {caller} is calling!", "Fine, picking up! Be quicker next time.", "Cut it! Do not answer people like that."),
                listOf("Yo {owner}, {caller} is calling. Answer or decline?", "Alright, answering.", "Done, call declined.")),
            Pack("ja", "Japanese 日本語", "ja-JP", "ja-JP", "切って,きって,切る,切ってください,cut", "出て,でて,出る,取って,とって,answer",
                "ミミコ,みみこ,mimiko,ミミ子",
                listOf("{owner}さん、{caller}から電話です。出ますか？それとも切りますか？", "はい、出ますね。", "はい、切りました。"),
                listOf("{owner}！{caller}から電話だよ！早く決めて！", "もう！出るよ！次は早くしてね。", "切ったよ！こんな電話は出ちゃダメ。"),
                listOf("{owner}、{caller}から電話だ。出るか、切るか。", "分かった。出る。", "通話を終了した。")),
            Pack("mr", "Marathi मराठी", "mr-IN", "mr-IN", "कट,कट कर,cut,बंद,काट", "उचल,उचला,उचलू,answer,पिक,receive", "मिमिको,मीमीको,mimiko,मिमी को",
                listOf("{owner}, {caller} चा कॉल येत आहे. उचलू की कट करू?", "ठीक आहे, उचलते.", "ठीक आहे, कट केला."),
                listOf("{owner}! {caller} चा कॉल वाजतोय, कधीपासून! पटकन सांग, उचलू की नाही!", "हो हो, उचलते आहे! पुढच्या वेळी लवकर सांग.", "कट केला! अशा लोकांचे कॉल उचलू नकोस."),
                listOf("ए {owner}, {caller} चा फोन आलाय. उचलू की कट करू?", "चल, उचलला.", "कट केला, टेन्शन नको.")),
            Pack("gu", "Gujarati ગુજરાતી", "gu-IN", "gu-IN", "કટ,કાપ,cut,બંધ", "ઉપાડ,ઉપાડો,answer,receive", "મિમિકો,mimiko",
                listOf("{owner}, {caller} નો કોલ આવી રહ્યો છે. ઉપાડું કે કાપી દઉં?", "ઠીક છે, હમણાં ઉપાડું છું.", "ઠીક છે, કાપી દીધો."),
                listOf("{owner}! {caller} નો કોલ વાગે છે, ક્યારનો! જલ્દી કહો, ઉપાડું કે નહીં!", "હા હા, ઉપાડું છું! આગલી વાર જલ્દી કહેજો.", "કાપી દીધો! આવા લોકોના કોલ ઉપાડશો નહીં."),
                listOf("એય {owner}, {caller} નો ફોન આવ્યો છે. ઉપાડું કે કાપું?", "ચાલ, ઉપાડ્યો.", "કાપી નાખ્યો, ટેન્શન નહીં.")),
            Pack("bn", "Bengali বাংলা", "bn-IN", "bn-IN", "কাট,কেটে দাও,cut,বন্ধ", "ধরো,ধর,answer,receive,তোলো", "মিমিকো,mimiko",
                listOf("{owner}, {caller} এর কল আসছে। ধরব নাকি কেটে দেব?", "ঠিক আছে, এখনই ধরছি।", "ঠিক আছে, কেটে দিলাম।"),
                listOf("{owner}! {caller} এর কল বাজছে, কখন থেকে! তাড়াতাড়ি বলো, ধরব নাকি না!", "হ্যাঁ হ্যাঁ, ধরছি! পরেরবার তাড়াতাড়ি বোলো।", "কেটে দিলাম! এরকম লোকের কল ধোরো না।"),
                listOf("এই {owner}, {caller} ফোন করেছে। ধরব, না কাটব?", "চল, ধরলাম।", "কেটে দিলাম, চিন্তা নেই।")),
            Pack("ta", "Tamil தமிழ்", "ta-IN", "ta-IN", "கட்,கட் பண்ணு,cut,நிறுத்து", "எடு,எடுங்க,answer,receive,pick", "மிமிகோ,mimiko",
                listOf("{owner}, {caller} அழைக்கிறார். எடுக்கட்டுமா, கட் பண்ணட்டுமா?", "சரி, இப்போது எடுக்கிறேன்.", "சரி, கட் பண்ணிட்டேன்."),
                listOf("{owner}! {caller} எவ்வளவு நேரமா அழைக்கிறார்! சீக்கிரம் சொல்லு, எடுக்கணுமா வேண்டாமா!", "சரி சரி, எடுக்கிறேன்! அடுத்த முறை சீக்கிரம் சொல்லு.", "கட் பண்ணிட்டேன்! இப்படிப்பட்டவங்க அழைப்பை எடுக்காதே."),
                listOf("ஏய் {owner}, {caller} போன் பண்றாங்க. எடுக்கவா, கட் பண்ணவா?", "சரி, எடுத்தாச்சு.", "கட் பண்ணிட்டேன், கவலை வேண்டாம்.")),
            Pack("te", "Telugu తెలుగు", "te-IN", "te-IN", "కట్,కట్ చెయ్యి,cut,ఆపు", "ఎత్తు,ఆన్సర్,answer,receive,pick", "మిమికో,mimiko",
                listOf("{owner}, {caller} కాల్ చేస్తున్నారు. ఎత్తనా లేక కట్ చేయనా?", "సరే, ఇప్పుడే ఎత్తుతున్నాను.", "సరే, కట్ చేశాను."),
                listOf("{owner}! {caller} ఎప్పటి నుంచో కాల్ చేస్తున్నారు! త్వరగా చెప్పు, ఎత్తనా వద్దా!", "సరే సరే, ఎత్తుతున్నా! ఈసారి త్వరగా చెప్పు.", "కట్ చేశాను! ఇలాంటి వాళ్ళ కాల్స్ ఎత్తకు."),
                listOf("ఏయ్ {owner}, {caller} ఫోన్ చేశారు. ఎత్తనా, కట్ చేయనా?", "సరే, ఎత్తాను.", "కట్ చేశాను, టెన్షన్ వద్దు.")),
            Pack("pa", "Punjabi ਪੰਜਾਬੀ", "pa-IN", "pa-IN", "ਕੱਟ,ਕੱਟ ਦਿਓ,cut,ਬੰਦ", "ਚੁੱਕ,ਚੁੱਕੋ,answer,receive,pick", "ਮਿਮਿਕੋ,mimiko",
                listOf("{owner}, {caller} ਦਾ ਕਾਲ ਆ ਰਿਹਾ ਹੈ। ਚੁੱਕਾਂ ਜਾਂ ਕੱਟ ਦੇਵਾਂ?", "ਠੀਕ ਹੈ, ਹੁਣੇ ਚੁੱਕਦੀ ਹਾਂ।", "ਠੀਕ ਹੈ, ਕੱਟ ਦਿੱਤਾ।"),
                listOf("{owner}! {caller} ਦਾ ਕਾਲ ਵੱਜ ਰਿਹਾ ਹੈ, ਕਦੋਂ ਦਾ! ਛੇਤੀ ਦੱਸੋ, ਚੁੱਕਾਂ ਜਾਂ ਨਹੀਂ!", "ਹਾਂ ਹਾਂ, ਚੁੱਕਦੀ ਹਾਂ! ਅਗਲੀ ਵਾਰ ਛੇਤੀ ਦੱਸੀਂ।", "ਕੱਟ ਦਿੱਤਾ! ਇਹੋ ਜਿਹੇ ਲੋਕਾਂ ਦਾ ਕਾਲ ਨਾ ਚੁੱਕੀਂ।"),
                listOf("ਓਏ {owner}, {caller} ਦਾ ਫ਼ੋਨ ਆਇਆ ਹੈ। ਚੁੱਕਾਂ ਕਿ ਕੱਟਾਂ?", "ਚੱਲ, ਚੁੱਕ ਲਿਆ।", "ਕੱਟ ਦਿੱਤਾ, ਟੈਨਸ਼ਨ ਨਾ ਲੈ।")),
            Pack("es", "Spanish Español", "es-ES", "es-ES", "corta,cortar,colgar,cuelga,cut,rechaza", "contesta,contestar,responde,atiende,answer", "mimiko,mimico,mimi ko",
                listOf("{owner}, {caller} te está llamando. ¿Contesto o corto?", "Vale, contesto ahora.", "Vale, llamada cortada."),
                listOf("¡{owner}! ¡{caller} lleva rato llamando! ¡Rápido, dime si contesto o no!", "¡Vale, vale, contesto! La próxima vez dímelo antes.", "¡Cortada! No contestes a gente así."),
                listOf("Eh {owner}, {caller} está llamando. ¿Contesto o corto?", "Venga, contesto.", "Hecho, llamada cortada.")),
            Pack("fr", "French Français", "fr-FR", "fr-FR", "coupe,couper,raccroche,raccrocher,refuse,cut", "décroche,décrocher,réponds,répondre,answer", "mimiko,mimico,mimi ko",
                listOf("{owner}, {caller} t'appelle. Je décroche ou je raccroche ?", "D'accord, je décroche.", "D'accord, appel coupé."),
                listOf("{owner} ! {caller} appelle depuis tout à l'heure ! Dis vite, je décroche ou pas !", "Oui oui, je décroche ! La prochaine fois, réponds plus vite.", "Coupé ! Ne réponds pas à ces gens-là."),
                listOf("Eh {owner}, {caller} appelle. Je décroche ou je coupe ?", "Allez, je décroche.", "Fait, appel refusé.")),
            Pack("ko", "Korean 한국어", "ko-KR", "ko-KR", "끊어,끊어줘,끊어요,cut", "받아,받아줘,받아요,answer", "미미코,mimiko",
                listOf("{owner}님, {caller}에게서 전화가 와요. 받을까요, 끊을까요?", "네, 지금 받을게요.", "네, 끊었어요."),
                listOf("{owner}! {caller} 전화가 계속 오잖아요! 빨리 말해요, 받을까요 말까요!", "알았어요, 받을게요! 다음엔 빨리 말해요.", "끊었어요! 이런 전화는 받지 마세요."),
                listOf("{owner}, {caller}한테 전화 왔어. 받을까, 끊을까?", "알았어, 받을게.", "끊었어, 걱정 마.")),
            Pack("ar", "Arabic العربية", "ar-SA", "ar-SA", "اقطع,اقفل,رفض,cut,أنهِ", "رد,أجب,answer,receive", "ميميكو,mimiko",
                listOf("{owner}، {caller} يتصل بك. هل أرد أم أرفض؟", "حسنًا، سأرد الآن.", "حسنًا، تم إنهاء المكالمة."),
                listOf("{owner}! {caller} يتصل منذ وقت طويل! قل بسرعة، هل أرد أم لا!", "حسنًا حسنًا، سأرد! في المرة القادمة قل بسرعة.", "تم القطع! لا ترد على أمثال هؤلاء."),
                listOf("يا {owner}، {caller} يتصل. أرد أم أقطع؟", "حسنًا، رددت.", "تم، قطعت المكالمة."))
        )

        val THEMES = linkedMapOf(
            "Sakura 🌸" to listOf("#FF6FA5", "#1A0B18", "#3A1030", "#2B1226", "#FFFFFF"),
            "Akatsuki 🔴" to listOf("#E0242F", "#080508", "#240A10", "#190D12", "#FFFFFF"),
            "Naruto 🍥" to listOf("#FF8A1F", "#0B1330", "#1B3A7A", "#15224A", "#FFFFFF"),
            "Cyber neon 💠" to listOf("#19F2D6", "#05060F", "#101B3D", "#0E1630", "#EAFBFF")
        )

        val LANGS = linkedMapOf("Hindi" to "hi-IN", "English (India)" to "en-IN", "English (US)" to "en-US", "Marathi" to "mr-IN",
            "Gujarati" to "gu-IN", "Bengali" to "bn-IN", "Tamil" to "ta-IN", "Telugu" to "te-IN", "Punjabi" to "pa-IN",
            "Urdu" to "ur-IN", "Japanese" to "ja-JP", "Korean" to "ko-KR", "Spanish" to "es-ES", "French" to "fr-FR", "Arabic" to "ar-SA")

        val DEF = mapOf(
            "name" to "Mimiko", "owner" to "बॉस", "lang" to "hi-IN", "lang2" to "en-IN", "mood" to "pyaari",
            "charUri" to "", "bgUri" to "", "lasterr" to "", "lastheard" to "", "cphotos" to "", "sms_active" to "",
            "th_accent" to "#FF6FA5", "th_bg1" to "#1A0B18", "th_bg2" to "#3A1030", "th_card" to "#2B1226", "th_text" to "#FFFFFF",
            "sch_from" to "23:00", "sch_to" to "07:00", "dnd_until" to "0",
            "sms_text" to "मैं अभी कॉल नहीं उठा सकता, थोड़ी देर में बात करता हूँ। (Mimiko auto-reply)",
            "sms_study" to "अभी पढ़ाई कर रहा हूँ, बाद में कॉल करता हूँ।",
            "sms_meet" to "अभी मीटिंग में हूँ, बाद में बात करता हूँ।",
            "sms_drive" to "गाड़ी चला रहा हूँ, बाद में कॉल करता हूँ।",
            "sos_numbers" to "", "sos_text" to "EMERGENCY! मुझे मदद चाहिए। मेरी लोकेशन:",
            "cut" to "cut,कट,काट,कट कर,डिस्कनेक्ट,रख दो,band,बंद,end call,decline,hang up,reject,disconnect",
            "ans" to "utha,उठा,उठाओ,answer,आंसर,ans,receive,रिसीव,pick,हाँ बोल,accept,pick up",
            "wake_words" to "mimiko,मिमिको,मीमिको,mimi ko,मिमी को,mimico,meemiko,mimeko,मिमेको,मीमी को,मिमीको,मीमीको,hey mimiko,ok mimiko",
            "greet" to "हेलो जी, मैं {name} बोल रही हूँ। {owner} अभी व्यस्त हैं, आप बताइए क्या काम है?",
            "rules" to "# naam ya number = persona ya cut\n# persona: pyaari, gussa, bindaas, tsundere, kawaii, madara, jarvis, shy, ice, villain\n# Mummy=pyaari\n# 98765=cut\nunknown=gussa",
            "cmd_silent" to "silent,साइलेंट,सायलेंट,चुप,चुप हो जाओ",
            "cmd_vibrate" to "vibrate,वाइब्रेट,वाइब्रेशन",
            "cmd_normal" to "ring on,sound on,घंटी चालू,रिंग चालू,रिंग ऑन,आवाज चालू",
            "cmd_dnd_on" to "dnd on,डीएनडी ऑन,डीएनडी चालू,do not disturb on,डू नॉट डिस्टर्ब,डिस्टर्ब ऑन",
            "cmd_dnd_off" to "dnd off,डीएनडी ऑफ,डीएनडी बंद,do not disturb off,डिस्टर्ब ऑफ",
            "cmd_autocut_on" to "auto cut on,autocut on,ऑटो कट ऑन,ऑटो कट चालू,सब कॉल काट,decline all calls",
            "cmd_autocut_off" to "auto cut off,autocut off,ऑटो कट ऑफ,ऑटो कट बंद",
            "cmd_time" to "time batao,टाइम बताओ,समय बताओ,कितने बजे,what time,tell me the time",
            "cmd_battery" to "battery,बैटरी",
            "cmd_repeat" to "dobara,दोबारा,फिर से बोलो,repeat,say again",
            "cmd_torch_on" to "torch on,flashlight on,टॉर्च चालू,टॉर्च ऑन,टोर्च ऑन,लाइट जलाओ",
            "cmd_torch_off" to "torch off,flashlight off,टॉर्च बंद,टॉर्च ऑफ,टोर्च ऑफ,लाइट बुझाओ",
            "cmd_vol_up" to "volume up,volume badhao,वॉल्यूम बढ़ाओ,वॉल्यूम बढ़ा,आवाज बढ़ाओ,louder",
            "cmd_vol_down" to "volume down,volume kam,वॉल्यूम कम,वॉल्यूम घटाओ,आवाज कम,quieter",
            "cmd_open" to "kholo,खोलो,open,खोल दो",
            "cmd_timer" to "timer,टाइमर",
            "cmd_alarm" to "alarm,अलार्म",
            "cmd_music" to "play music,pause music,गाना चलाओ,गाना रोको,music play,music pause,गाना बंद,play pause",
            "cmd_next" to "next song,next track,अगला गाना",
            "cmd_prev" to "previous song,previous track,पिछला गाना",
            "cmd_find" to "find my phone,where are you,कहाँ हो,फोन ढूंढो,फोन कहाँ है,kahan ho",
            "cmd_find_stop" to "stop ringing,bas ruko,बस रुको,रुक जाओ,stop,बस",
            "cmd_note" to "note likho,नोट लिखो,note down,take note,याद रखो",
            "cmd_notes_read" to "notes padho,नोट्स पढ़ो,read notes,मेरे नोट्स",
            "cmd_call" to "ko call,को कॉल,call lagao,कॉल लगाओ,phone lagao,call karo",
            "cmd_sms" to "message bhejo,मैसेज भेजो,sms bhejo,एसएमएस भेजो,send message,text karo",
            "cmd_callback" to "callback,wapas call,वापस कॉल,call back,कॉलबैक",
            "cmd_briefing" to "briefing,ब्रीफिंग,good morning,गुड मॉर्निंग",
            "cmd_birthday" to "birthday,जन्मदिन,बर्थडे",
            "cmd_sos" to "emergency,इमरजेंसी,sos,help me,मदद करो",
            "cmd_speaker_on" to "speaker on,स्पीकर ऑन,स्पीकर चालू",
            "cmd_speaker_off" to "speaker off,स्पीकर ऑफ,स्पीकर बंद",
            "cmd_mic_mute" to "mic mute,माइक म्यूट,mute call,माइक बंद",
            "cmd_mic_unmute" to "mic unmute,माइक चालू,unmute call,माइक अनम्यूट",
            "cmd_mode_sleep" to "sleep mode,स्लीप मोड,सोने का मोड,सोने जा रहा हूँ",
            "cmd_mode_study" to "study mode,स्टडी मोड,पढ़ाई मोड",
            "cmd_mode_game" to "gaming mode,गेमिंग मोड",
            "cmd_mode_meet" to "meeting mode,मीटिंग मोड",
            "cmd_mode_drive" to "driving mode,ड्राइविंग मोड,गाड़ी चला रहा हूँ",
            "cmd_mode_normal" to "normal mode,नॉर्मल मोड,सामान्य मोड,mode off",
            "cmd_reply" to "reply,रिप्लाई,जवाब दो,जवाब भेजो,reply karo",
            "cmd_back" to "go back,peeche jao,पीछे जाओ,वापस जाओ,back karo",
            "cmd_home" to "go home,home jao,होम जाओ,होम स्क्रीन",
            "cmd_recents" to "recent apps,recents,रीसेंट ऐप्स,रीसेंट",
            "cmd_notif" to "open notifications,notification kholo,नोटिफिकेशन खोलो,notification dikhao",
            "cmd_scroll_down" to "scroll down,neeche scroll,नीचे स्क्रॉल,नीचे जाओ",
            "cmd_scroll_up" to "scroll up,upar scroll,ऊपर स्क्रॉल,ऊपर जाओ",
            "cmd_click" to "click on,tap on,क्लिक करो,दबाओ,press,click",
            "cmd_type" to "type,टाइप करो,type karo",
            "cmd_screenshot" to "screenshot,स्क्रीनशॉट",
            "ai_model" to "", "ai_provider" to "gemini", "ai_url" to "https://api.groq.com/openai/v1/chat/completions", "ai_key" to "", "heardlog" to "", "ui_lang" to "hi",
            "shortcuts" to "# phrase=action (comma se kai phrase bhi de sakte ho)\n# actions: open:whatsapp | call:Papa | sms:Papa:aa raha hu | url:google.navigation:q=home | say:All the best | cmd:torch on\n# ghar chalo=url:google.navigation:q=home\n# papa ko phone=call:Papa",
            "routines" to "# name=step;step;step   (har step ek command hota hai)\ngood night=sleep mode;alarm 6:30 am\nwork mode=meeting mode;torch off"
        )
    }
}
