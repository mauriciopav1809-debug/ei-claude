package com.eiclaude

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.view.KeyEvent

object SpotifyHelper {
    fun play(c: Context, query: String) {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(query))).apply {
            setPackage("com.spotify.music")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        c.startActivity(i)
        Thread.sleep(2500)
        key(c, KeyEvent.KEYCODE_MEDIA_PLAY)
    }

    fun control(c: Context, action: String) {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        when (action) {
            "pause" -> key(c, KeyEvent.KEYCODE_MEDIA_PAUSE)
            "resume" -> key(c, KeyEvent.KEYCODE_MEDIA_PLAY)
            "next" -> key(c, KeyEvent.KEYCODE_MEDIA_NEXT)
            "previous" -> key(c, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            "volume_up" -> repeat(2) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0) }
            "volume_down" -> repeat(2) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0) }
        }
    }

    private fun key(c: Context, code: Int) {
        val am = c.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
    }
}
