package com.mimiko.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*

class ChatActivity : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var sv: ScrollView
    private lateinit var p: Prefs
    private var accent = 0
    private var cardC = 0

    private fun dp(v: Int) = Ui.dp(this, v)

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        p = Prefs(this)
        accent = Ui.col(p.g("th_accent"), 0xFFFF6FA5.toInt())
        cardC = Ui.col(p.g("th_card"), 0xFF2B1226.toInt())
        val bg1 = Ui.col(p.g("th_bg1"), 0xFF1A0B18.toInt())
        window.statusBarColor = bg1; window.navigationBarColor = bg1
        val root = LinearLayout(this); root.orientation = LinearLayout.VERTICAL; root.setBackgroundColor(bg1)
        root.setPadding(dp(12), dp(28), dp(12), dp(12))
        val title = TextView(this); title.text = "💬 " + p.g("name") + " chat"; title.textSize = 22f
        title.setTextColor(accent); title.setPadding(dp(4), 0, 0, dp(8)); root.addView(title)
        sv = ScrollView(this); list = LinearLayout(this); list.orientation = LinearLayout.VERTICAL
        sv.addView(list); root.addView(sv, LinearLayout.LayoutParams(-1, 0, 1f))
        val row = LinearLayout(this); row.gravity = Gravity.CENTER_VERTICAL; row.setPadding(0, dp(8), 0, 0)
        val input = EditText(this); input.hint = "Kuch bolo ya type karo..."; input.setTextColor(Color.WHITE)
        input.setHintTextColor(0x99FFFFFF.toInt()); input.background = Ui.box(0x22FFFFFF, 20, this)
        input.setPadding(dp(14), dp(10), dp(14), dp(10))
        row.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        val send = Button(this); send.text = "➤"; send.setTextColor(Color.WHITE); send.background = Ui.box(accent, 24, this)
        val lp = LinearLayout.LayoutParams(dp(56), dp(48)); lp.leftMargin = dp(8)
        row.addView(send, lp)
        root.addView(row)
        setContentView(root)
        send.setOnClickListener {
            val t = input.text.toString().trim()
            if (t.isEmpty()) return@setOnClickListener
            input.setText("")
            if (!CallService.running) Toast.makeText(this, "Pehle Mimiko START karo", Toast.LENGTH_LONG).show()
            else startService(Intent(this, CallService::class.java).setAction(CallService.ACT_CMD).putExtra("text", t))
        }
        ChatBus.onChange = { runOnUiThread { render() } }
        render()
    }

    private fun render() {
        list.removeAllViews()
        val copy = synchronized(ChatBus.msgs) { ArrayList(ChatBus.msgs) }
        if (copy.isEmpty()) {
            val h = TextView(this); h.text = "Yahan tumhari aur Mimiko ki baatein dikhengi. Command ya sawaal type karo."
            h.setTextColor(0xB3FFFFFF.toInt()); list.addView(h)
        }
        for ((who, text) in copy) {
            val mine = who == "u"
            val b = TextView(this); b.text = text; b.textSize = 15f; b.setTextColor(Color.WHITE)
            b.setPadding(dp(14), dp(10), dp(14), dp(10))
            b.background = Ui.box(if (mine) accent else cardC, 18, this)
            val lp = LinearLayout.LayoutParams(-2, -2); lp.setMargins(if (mine) dp(48) else 0, dp(4), if (mine) 0 else dp(48), dp(4))
            lp.gravity = if (mine) Gravity.END else Gravity.START
            list.addView(b, lp)
        }
        sv.post { sv.fullScroll(View.FOCUS_DOWN) }
    }

    override fun onDestroy() { ChatBus.onChange = null; super.onDestroy() }
}
