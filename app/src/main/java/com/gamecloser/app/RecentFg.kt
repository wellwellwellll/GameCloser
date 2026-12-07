package com.gamecloser.app

import android.content.Context
import java.io.File

/**
 * Tiny shared history of which apps were last in the foreground (most recent first).
 * Written by [KillerService] (runs in its own process), read by the close logic.
 * A plain file is used because it is safe across processes.
 */
object RecentFg {
    private const val MAX = 8

    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, "recent_fg")

    @Synchronized
    fun read(ctx: Context): List<String> = try {
        file(ctx).readLines().filter { it.isNotBlank() }
    } catch (e: Exception) {
        emptyList()
    }

    @Synchronized
    fun touch(ctx: Context, pkg: String) {
        val cur = read(ctx)
        if (cur.firstOrNull() == pkg) return
        write(ctx, (listOf(pkg) + cur.filter { it != pkg }).take(MAX))
    }

    @Synchronized
    fun remove(ctx: Context, pkg: String) {
        write(ctx, read(ctx).filter { it != pkg })
    }

    private fun write(ctx: Context, list: List<String>) {
        try {
            file(ctx).writeText(list.joinToString("\n"))
        } catch (_: Exception) {
        }
    }
}
