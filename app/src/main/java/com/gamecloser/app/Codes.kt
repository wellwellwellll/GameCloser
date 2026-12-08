package com.gamecloser.app

import android.view.KeyEvent

/**
 * The two built-in button codes, entered one press after another while playing:
 *
 *   Close Game:     Up Up Down Down Left Right Left Right  B A Y X
 *   Close Frontend: B A Y X  Up Up Down Down Left Right Left Right
 *
 * Face buttons are matched in every Nintendo/Xbox mapping variant (see [variant]).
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

    /**
     * The Thor has a Nintendo layout (A right, B bottom, X top, Y left). Depending on how its firmware reports the
     * face buttons, A and B may arrive swapped, X and Y may arrive swapped, or both, so all four mappings are accepted.
     */
    private fun variant(seq: List<Int>, swapAB: Boolean, swapXY: Boolean) = seq.map {
        when (it) {
            A -> if (swapAB) B else A
            B -> if (swapAB) A else B
            X -> if (swapXY) Y else X
            Y -> if (swapXY) X else Y
            else -> it
        }
    }

    private fun variants(seq: List<Int>): List<List<Int>> = listOf(
        variant(seq, false, false),
        variant(seq, true, true),
        variant(seq, true, false),
        variant(seq, false, true)
    ).distinct()

    private val game = dpadPart + facePart
    private val front = facePart + dpadPart

    val GAME: List<List<Int>> = variants(game)
    val FRONT: List<List<Int>> = variants(front)

    /** Every button that appears in a code. */
    val KEYS: Set<Int> = (GAME + FRONT).flatten().toSet()

    const val LENGTH = 12

    /** The code is abandoned if you wait longer than this between two presses. */
    const val GAP_MS = 3000L
}
