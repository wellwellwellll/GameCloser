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

/** Button combos that close the game / the frontend while you are playing. */
object Combo {
    const val GAME = "combo_game"
    const val FRONT = "combo_front"

    /** How long the whole combo must be held before it fires. */
    const val HOLD_MS = 1000L

    fun get(ctx: Context, key: String): Set<Int> =
        Cfg.get(ctx, key)?.split(',')?.mapNotNull { it.trim().toIntOrNull() }?.toSet() ?: emptySet()

    fun set(ctx: Context, key: String, keys: Set<Int>) =
        Cfg.put(ctx, key, keys.sorted().joinToString(","))

    fun label(keys: Set<Int>): String =
        if (keys.isEmpty()) "not set"
        else keys.joinToString(" + ") { KeyEvent.keyCodeToString(it).removePrefix("KEYCODE_").replace('_', ' ') }
}
