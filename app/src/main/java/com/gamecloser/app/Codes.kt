package com.gamecloser.app

import android.view.KeyEvent

/**
 * The two built-in button codes, entered one press after another while playing, using only the face buttons
 * (the Thor's d-pad is not visible to the button watcher, but the face buttons are).
 *
 * The classic Up Up Down Down Left Right Left Right pattern is typed on the face buttons in their Nintendo-layout
 * positions: Up = X (top), Down = B (bottom), Left = Y (left), Right = A (right).
 *
 *   Close Game:     X X B B Y A Y A  B A Y X
 *   Close Frontend: B A Y X  X X B B Y A Y A
 *
 * Face buttons are matched in every Nintendo/Xbox mapping variant (see [variant]).
 */
object Codes {
    private const val A = KeyEvent.KEYCODE_BUTTON_A
    private const val B = KeyEvent.KEYCODE_BUTTON_B
    private const val X = KeyEvent.KEYCODE_BUTTON_X
    private const val Y = KeyEvent.KEYCODE_BUTTON_Y

    // Up Up Down Down Left Right Left Right, on the face buttons (Up=X, Down=B, Left=Y, Right=A)
    private val konamiPart = listOf(X, X, B, B, Y, A, Y, A)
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

    private val game = konamiPart + facePart
    private val front = facePart + konamiPart

    val GAME: List<List<Int>> = variants(game)
    val FRONT: List<List<Int>> = variants(front)

    /** Every button that appears in a code. */
    val KEYS: Set<Int> = (GAME + FRONT).flatten().toSet()

    const val LENGTH = 12

    /** The code is abandoned if you wait longer than this between two presses. */
    const val GAP_MS = 3000L
}
