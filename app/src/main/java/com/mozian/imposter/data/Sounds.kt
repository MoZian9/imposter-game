package com.mozian.imposter.data

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.mozian.imposter.R

/**
 * Every sound in the game, in one place so one switch turns all of them off together:
 * the room starting, the room ending, the turn moving, a preset line sent, a written line sent.
 *
 * SoundPool decodes a sample in the background, and a play() that lands before the sample is
 * ready is dropped silently. So a sound asked for too early is held and played the moment its
 * sample finishes loading, instead of being lost.
 */
object Sounds {
    private var pool: SoundPool? = null
    private val ids = HashMap<Int, Int>()
    private val loaded = HashSet<Int>()
    private val held = HashMap<Int, Int>()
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
        p.setOnLoadCompleteListener { pool, sampleId, status ->
            if (status == 0) {
                loaded.add(sampleId)
                val waiting = held.remove(sampleId) ?: 0
                repeat(waiting) { pool.play(sampleId, 1f, 1f, 1, 0, 1f) }
            }
        }
        pool = p
        listOf(R.raw.s_start, R.raw.s_end, R.raw.s_turn, R.raw.s_phrase, R.raw.s_msg,
            R.raw.s_join, R.raw.s_friend, R.raw.s_request, R.raw.s_gift, R.raw.s_myturn).forEach {
            ids[it] = p.load(ctx, it, 1)
        }
    }

    fun play(res: Int) {
        if (!enabled) return
        val p = pool ?: return
        val id = ids[res] ?: return
        if (id == 0) return
        if (loaded.contains(id)) {
            p.play(id, 1f, 1f, 1, 0, 1f)
        } else {
            held[id] = (held[id] ?: 0) + 1
        }
    }
}
