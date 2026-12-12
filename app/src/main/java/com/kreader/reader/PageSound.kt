package com.kreader.reader

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.kreader.R

/**
 * Page-turn sound. One [SoundPool] for the whole app, loaded once; playing is a cheap call
 * with no allocation. Uses the "sonification" usage, so it follows the system sound volume
 * and stays quiet when the phone is on silent/vibrate.
 */
class PageSound(context: Context) {
    private val pool = SoundPool.Builder()
        .setMaxStreams(2)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()

    @Volatile
    private var loaded = false
    private val soundId: Int

    init {
        pool.setOnLoadCompleteListener { _, id, status -> if (status == 0 && id == soundId) loaded = true }
        soundId = pool.load(context, R.raw.page_turn, 1)
    }

    fun play() {
        if (!loaded) return
        pool.play(soundId, 0.45f, 0.45f, 1, 0, 1f)
        android.util.Log.d("KReaderSound", "page turn sound")
    }
}
