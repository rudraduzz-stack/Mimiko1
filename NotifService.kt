package com.mimiko.app

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class NotifService : NotificationListenerService() {
    companion object {
        var lastAction: Notification.Action? = null

        fun reply(ctx: Context, text: String): Boolean {
            val a = lastAction ?: return false
            val ris = a.remoteInputs ?: return false
            if (ris.isEmpty()) return false
            return try {
                val i = Intent(); val b = Bundle()
                for (r in ris) b.putCharSequence(r.resultKey, text)
                RemoteInput.addResultsToIntent(ris, i, b)
                a.actionIntent.send(ctx, 0, i)
                true
            } catch (e: Exception) { false }
        }
    }

    private var last = ""
    private var lastAt = 0L
    private val apps = setOf("com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.google.android.apps.messaging",
        "com.android.mms", "com.samsung.android.messaging", "org.thoughtcrime.securesms", "com.facebook.orca", "com.instagram.android")

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            val n = sbn.notification
            if (sbn.packageName == packageName || sbn.isOngoing || (n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
            if (n.category != Notification.CATEGORY_MESSAGE && sbn.packageName !in apps) return
            val acts = n.actions
            if (acts != null) for (a in acts) {
                val ri = a.remoteInputs
                if (ri != null && ri.isNotEmpty()) { lastAction = a; break }
            }
            if (!Prefs(this).b("readmsg") || !CallService.running) return
            val ex = n.extras
            val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
            var text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: return
            if (text.contains("otp", true) || text.contains("verification", true) || text.contains("ओटीपी")) return
            if (text.length > 160) text = text.substring(0, 160)
            val key = "$title|$text"; val now = SystemClock.elapsedRealtime()
            if (key == last && now - lastAt < 5000) return
            last = key; lastAt = now
            val app = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString() } catch (e: Exception) { "Message" }
            startService(Intent(this, CallService::class.java).setAction(CallService.ACT_SPEAK)
                .putExtra("app", app).putExtra("title", title).putExtra("text", text))
        } catch (e: Exception) {}
    }
}
