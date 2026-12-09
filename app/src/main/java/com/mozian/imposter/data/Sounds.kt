package com.mozian.imposter.data

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.mozian.imposter.R

/**
 * The five room sounds, in one place so the in-room switch turns all of them off together:
 * the room starting, the room ending, the turn moving, a preset line sent, a written line sent.
 */
object Sounds {
    private var pool: SoundPool? = null
    private val ids = HashMap<Int, Int>()
    var enabled = true

    fun init(ctx: Context) {
        if (pool != null) return
        val p = SoundPool.Builder()
            .setMaxStreams(3)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
        pool = p
        listOf(R.raw.s_start, R.raw.s_end, R.raw.s_turn, R.raw.s_phrase, R.raw.s_msg).forEach {
            ids[it] = p.load(ctx, it, 1)
        }
    }

    fun play(res: Int) {
        if (!enabled) return
        val p = pool ?: return
        val id = ids[res] ?: return
        p.play(id, 0.9f, 0.9f, 1, 0, 1f)
    }
}
