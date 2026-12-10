package com.eiclaude

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.provider.AlarmClock
import android.provider.MediaStore
import android.view.KeyEvent

object Actions {
    private val pkgs = mapOf(
        "spotify" to "com.spotify.music",
        "youtube_music" to "com.google.android.apps.youtube.music",
        "deezer" to "deezer.android.app"
    )

    // "Tocar a partir da busca": o app toca direto o resultado (mesmo comando do Google Assistente)
    fun play(c: Context, query: String, app: String?): Boolean {
        val pkg = pkgs[app ?: "spotify"]
        val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
            putExtra(SearchManager.QUERY, query)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (pkg != null && isInstalled(c, pkg)) i.setPackage(pkg)
        return try { c.startActivity(i); true } catch (e: Exception) { false }
    }

    fun media(c: Context, action: String) {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val s = AudioManager.STREAM_MUSIC
        when (action) {
            "pause" -> key(am, KeyEvent.KEYCODE_MEDIA_PAUSE)
            "resume" -> key(am, KeyEvent.KEYCODE_MEDIA_PLAY)
            "next" -> key(am, KeyEvent.KEYCODE_MEDIA_NEXT)
            "previous" -> key(am, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            "volume_up" -> repeat(3) { am.adjustStreamVolume(s, AudioManager.ADJUST_RAISE, 0) }
            "volume_down" -> repeat(3) { am.adjustStreamVolume(s, AudioManager.ADJUST_LOWER, 0) }
            "volume_max" -> am.setStreamVolume(s, am.getStreamMaxVolume(s), 0)
            "mute" -> am.setStreamVolume(s, 0, 0)
        }
    }

    fun timer(c: Context, seconds: Int, label: String?) = start(c, Intent(AlarmClock.ACTION_SET_TIMER).apply {
        putExtra(AlarmClock.EXTRA_LENGTH, seconds)
        putExtra(AlarmClock.EXTRA_MESSAGE, label ?: "Timer")
        putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    })

    fun alarm(c: Context, h: Int, m: Int, label: String?) = start(c, Intent(AlarmClock.ACTION_SET_ALARM).apply {
        putExtra(AlarmClock.EXTRA_HOUR, h)
        putExtra(AlarmClock.EXTRA_MINUTES, m)
        putExtra(AlarmClock.EXTRA_MESSAGE, label ?: "Alarme")
        putExtra(AlarmClock.EXTRA_SKIP_UI, true)
    })

    fun openApp(c: Context, name: String): Boolean {
        val pm = c.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val match = pm.queryIntentActivities(launcher, 0)
            .firstOrNull { it.loadLabel(pm).toString().contains(name, ignoreCase = true) } ?: return false
        return start(c, pm.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return false)
    }

    private fun start(c: Context, i: Intent): Boolean =
        try { c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (e: Exception) { false }

    private fun isInstalled(c: Context, pkg: String) =
        try { c.packageManager.getPackageInfo(pkg, 0); true } catch (e: Exception) { false }

    private fun key(am: AudioManager, code: Int) {
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
}
