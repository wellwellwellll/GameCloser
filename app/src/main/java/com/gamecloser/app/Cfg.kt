package com.gamecloser.app

import android.content.Context
import android.view.KeyEvent
import java.io.File
import java.util.Properties

/**
 * Settings shared between Game Closer's two processes (the app and the background watcher).
 * A small file that is re-read on every access, so a change made in the app is seen by the watcher
 * straight away (SharedPreferences caches per process and would go stale).
 * Old SharedPreferences values are used as a fallback so an update keeps your existing choices.
 */
object Cfg {
    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, "cfg.properties")

    @Synchronized
    private fun load(ctx: Context): Properties {
        val p = Properties()
        try {
            file(ctx).inputStream().use { p.load(it) }
        } catch (_: Exception) {
        }
        return p
    }

    @Synchronized
    fun get(ctx: Context, key: String): String? {
        val p = load(ctx)
        if (p.containsKey(key)) return p.getProperty(key)?.takeIf { it.isNotBlank() }
        return try {
            ctx.applicationContext.getSharedPreferences("cfg", Context.MODE_PRIVATE).getString(key, null)
        } catch (_: Exception) {
            null
        }
    }

    /** An empty [value] means "cleared". */
    @Synchronized
    fun put(ctx: Context, key: String, value: String) {
        val p = load(ctx)
        p.setProperty(key, value)
        val f = file(ctx)
        val tmp = File(f.parentFile, "cfg.properties.tmp")
        try {
            tmp.outputStream().use { p.store(it, null) }
            tmp.renameTo(f)
        } catch (_: Exception) {
        }
    }
}

/**
 * Button codes (like a cheat code) that close the game / the frontend while you are playing.
 * A code is an ordered list of button presses, e.g. UP UP DOWN DOWN LEFT RIGHT LEFT RIGHT B A Y X.
 */
object Combo {
    const val GAME = "seq_game"
    const val FRONT = "seq_front"

    /** The code is abandoned if you wait longer than this between two presses. */
    const val GAP_MS = 3000L
    const val MIN_LEN = 4
    const val MAX_LEN = 24

    fun get(ctx: Context, key: String): List<Int> =
        Cfg.get(ctx, key)?.split(',')?.mapNotNull { it.trim().toIntOrNull() } ?: emptyList()

    fun set(ctx: Context, key: String, seq: List<Int>) =
        Cfg.put(ctx, key, seq.joinToString(","))

    fun label(seq: List<Int>): String =
        if (seq.isEmpty()) "not set"
        else seq.joinToString(" > ") { KeyEvent.keyCodeToString(it).removePrefix("KEYCODE_").replace('_', ' ') }
}
