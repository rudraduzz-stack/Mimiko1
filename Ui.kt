package com.mimiko.app

import android.animation.Animator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.*

object Ui {
    fun col(s: String, d: Int): Int = try { Color.parseColor(s.trim()) } catch (e: Exception) { d }
    fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()
    fun box(color: Int, r: Int, c: Context): GradientDrawable {
        val g = GradientDrawable(); g.setColor(color); g.cornerRadius = dp(c, r).toFloat(); return g
    }

    fun callView(c: Context, p: Prefs, name: String, num: String, line: String, mood: String, photo: String,
                 onAns: () -> Unit, onCut: () -> Unit): View {
        val per = Prefs.persona(mood)
        val root = FrameLayout(c)
        root.setBackgroundColor(per.bg)
        var target: View? = null
        val uri = photo.ifBlank { p.g("charUri") }
        if (uri.isNotBlank()) {
            val iv = ImageView(c)
            iv.scaleType = ImageView.ScaleType.CENTER_CROP
            try { iv.setImageURI(Uri.parse(uri)) } catch (e: Exception) {}
            root.addView(iv, FrameLayout.LayoutParams(-1, -1))
            target = iv
        } else {
            val em = TextView(c); em.text = per.emoji; em.textSize = 110f; em.gravity = Gravity.CENTER
            val lp = FrameLayout.LayoutParams(-1, -1); lp.bottomMargin = dp(c, 260)
            root.addView(em, lp)
            target = em
        }
        val shade = View(c)
        shade.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x55000000, 0x00000000, 0xEE000000.toInt()))
        root.addView(shade, FrameLayout.LayoutParams(-1, -1))

        val top = TextView(c); top.text = per.emoji + "  Incoming call • " + per.title
        top.setTextColor(Color.WHITE); top.textSize = 14f; top.gravity = Gravity.CENTER
        val tl = FrameLayout.LayoutParams(-1, -2, Gravity.TOP); tl.topMargin = dp(c, 48)
        root.addView(top, tl)

        val col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL; col.gravity = Gravity.CENTER_HORIZONTAL
        col.setPadding(dp(c, 24), 0, dp(c, 24), dp(c, 40))
        fun tv(t: String, sz: Float, color: Int): TextView {
            val x = TextView(c); x.text = t; x.textSize = sz; x.setTextColor(color); x.gravity = Gravity.CENTER
            x.setPadding(0, dp(c, 8), 0, 0); x.setShadowLayer(8f, 0f, 2f, Color.BLACK); return x
        }
        col.addView(tv(name, 30f, Color.WHITE))
        if (num.isNotBlank()) col.addView(tv(num, 14f, 0xFFCCCCCC.toInt()))
        col.addView(tv(line, 19f, Color.WHITE))

        // swipe slider
        val track = FrameLayout(c)
        track.background = box(0x33FFFFFF, 36, c)
        val hl = TextView(c); hl.text = "◀ काटो"; hl.setTextColor(0xFFFF8A80.toInt()); hl.textSize = 14f
        val hr = TextView(c); hr.text = "उठाओ ▶"; hr.setTextColor(0xFF69F0AE.toInt()); hr.textSize = 14f
        val ll = FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL); ll.leftMargin = dp(c, 22)
        val rl = FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL); rl.rightMargin = dp(c, 22)
        track.addView(hl, ll); track.addView(hr, rl)
        val thumb = TextView(c); thumb.text = "📞"; thumb.textSize = 26f; thumb.gravity = Gravity.CENTER
        thumb.background = box(Color.WHITE, 36, c)
        track.addView(thumb, FrameLayout.LayoutParams(dp(c, 68), dp(c, 68), Gravity.CENTER))
        thumb.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                val max = (track.width - v.width) / 2f
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { sx = e.rawX; v.parent.requestDisallowInterceptTouchEvent(true) }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (e.rawX - sx).coerceIn(-max, max)
                        v.translationX = dx
                        track.background = box(if (dx > max * 0.4f) 0x5534C759 else if (dx < -max * 0.4f) 0x55E53935 else 0x33FFFFFF, 36, c)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val dx = v.translationX
                        if (dx > max * 0.8f) { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onAns() }
                        else if (dx < -max * 0.8f) { v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onCut() }
                        else { v.animate().translationX(0f).setDuration(200).start(); track.background = box(0x33FFFFFF, 36, c) }
                    }
                }
                return true
            }
        })
        val tlp = LinearLayout.LayoutParams(-1, dp(c, 76)); tlp.topMargin = dp(c, 24)
        col.addView(track, tlp)

        val row = LinearLayout(c); row.gravity = Gravity.CENTER; row.setPadding(0, dp(c, 14), 0, 0)
        fun b(t: String, color: Int, a: () -> Unit): Button {
            val x = Button(c); x.text = t; x.setTextColor(Color.WHITE); x.textSize = 16f; x.isAllCaps = false
            x.background = box(color, 28, c); x.setOnClickListener { a() }; return x
        }
        fun lpm(): LinearLayout.LayoutParams { val l = LinearLayout.LayoutParams(0, dp(c, 52), 1f); l.setMargins(dp(c, 8), 0, dp(c, 8), 0); return l }
        row.addView(b("📞 उठाओ", 0xFF1FA24A.toInt(), onAns), lpm())
        row.addView(b("✖ काटो", 0xFFD93535.toInt(), onCut), lpm())
        col.addView(row, LinearLayout.LayoutParams(-1, -2))
        root.addView(col, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        // character animation
        val anims = ArrayList<Animator>()
        target?.let { tg ->
            for (prop in listOf(View.SCALE_X, View.SCALE_Y)) {
                val a = ObjectAnimator.ofFloat(tg, prop, 1f, 1.06f)
                a.duration = 800; a.repeatCount = ValueAnimator.INFINITE; a.repeatMode = ValueAnimator.REVERSE
                a.start(); anims.add(a)
            }
            if (per.tone == "angry") {
                val sh = ObjectAnimator.ofFloat(tg, View.TRANSLATION_X, -6f, 6f)
                sh.duration = 70; sh.repeatCount = ValueAnimator.INFINITE; sh.repeatMode = ValueAnimator.REVERSE
                sh.start(); anims.add(sh)
            }
        }
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) { for (a in anims) a.cancel() }
        })
        return root
    }
}
