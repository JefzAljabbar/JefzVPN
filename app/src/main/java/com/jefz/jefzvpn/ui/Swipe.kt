package com.jefz.jefzvpn.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Deteksi swipe horizontal yang sensitif: memantau di pass Initial (sebelum list/scroll di dalamnya),
 * tanpa mengonsumsi event, jadi tetap terpicu walau gerakan agak diagonal atau dimulai di atas list.
 * [toLeft] = true untuk swipe kanan -> kiri, false untuk kiri -> kanan.
 */
fun Modifier.onHorizontalSwipe(toLeft: Boolean, onSwipe: () -> Unit): Modifier =
    pointerInput(toLeft) {
        val threshold = 36.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var dx = 0f
            var dy = 0f
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.changedToUp()) break
                val d = change.positionChange()
                dx += d.x
                dy += d.y
                val dir = if (toLeft) -dx else dx
                if (dir > threshold && abs(dx) > abs(dy) * 1.5f) {
                    onSwipe()
                    break
                }
            }
        }
    }
