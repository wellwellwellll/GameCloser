package com.gamecloser.app

import android.view.KeyEvent

/**
 * The two built-in button codes, entered one press after another while playing:
 *
 *   Close Game:     Up Up Down Down Left Right Left Right  B A Y X
 *   Close Frontend: B A Y X  Up Up Down Down Left Right Left Right
 *
 * Some handhelds report the face buttons swapped (A<->B, X<->Y) compared with their printed labels,
 * so each code also matches its swapped-layout version.
 */
object Codes {
    private const val UP = KeyEvent.KEYCODE_DPAD_UP
    private const val DOWN = KeyEvent.KEYCODE_DPAD_DOWN
    private const val LEFT = KeyEvent.KEYCODE_DPAD_LEFT
    private const val RIGHT = KeyEvent.KEYCODE_DPAD_RIGHT
    private const val A = KeyEvent.KEYCODE_BUTTON_A
    private const val B = KeyEvent.KEYCODE_BUTTON_B
    private const val X = KeyEvent.KEYCODE_BUTTON_X
    private const val Y = KeyEvent.KEYCODE_BUTTON_Y

    private val dpadPart = listOf(UP, UP, DOWN, DOWN, LEFT, RIGHT, LEFT, RIGHT)
    private val facePart = listOf(B, A, Y, X)

    private fun swapped(seq: List<Int>) = seq.map {
        when (it) {
            A -> B
            B -> A
            X -> Y
            Y -> X
            else -> it
        }
    }

    private val game = dpadPart + facePart
    private val front = facePart + dpadPart

    val GAME: List<List<Int>> = listOf(game, swapped(game))
    val FRONT: List<List<Int>> = listOf(front, swapped(front))

    /** Every button that appears in a code. */
    val KEYS: Set<Int> = (GAME + FRONT).flatten().toSet()

    const val LENGTH = 12

    /** The code is abandoned if you wait longer than this between two presses. */
    const val GAP_MS = 3000L
}
