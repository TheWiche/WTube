package com.wtube.app.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset

/**
 * Lets a remote use a web page, which expects a finger: the arrows move a pointer over it and OK
 * taps where the pointer is.
 */
class RemotePointer(private val page: View) {
    private var moved by mutableStateOf<Offset?>(null)
    private var pressed = false

    /** Where the pointer is, in the page's pixels; the middle until it moves. */
    fun position(width: Float, height: Float): Offset = moved ?: Offset(width / 2, height / 2)

    /** True when the key was one the pointer uses. */
    fun handle(event: KeyEvent): Boolean {
        val down = event.action == KeyEvent.ACTION_DOWN
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> if (down) move(-1, 0, event.repeatCount)
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (down) move(1, 0, event.repeatCount)
            KeyEvent.KEYCODE_DPAD_UP -> if (down) move(0, -1, event.repeatCount)
            KeyEvent.KEYCODE_DPAD_DOWN -> if (down) move(0, 1, event.repeatCount)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                // Only a press that began here: the keyboard may close on a press and leave its release.
                if (!down && pressed) tap()
                pressed = down
            }
            else -> return false
        }
        return true
    }

    private fun move(x: Int, y: Int, repeat: Int) {
        val density = page.resources.displayMetrics.density
        // Holding an arrow speeds up.
        val step = (20 + repeat.coerceAtMost(10) * 5) * density
        val from = position(page.width.toFloat(), page.height.toFloat())
        val margin = 40 * density
        val toX = (from.x + x * step).coerceIn(0f, (page.width - 1f).coerceAtLeast(0f))
        var toY = (from.y + y * step).coerceIn(0f, (page.height - 1f).coerceAtLeast(0f))
        // Near the top or bottom, the page moves under the pointer.
        if (y < 0 && from.y - step < margin && page.canScrollVertically(-1)) {
            page.scrollBy(0, -step.toInt())
            toY = from.y
        } else if (y > 0 && from.y + step > page.height - margin && page.canScrollVertically(1)) {
            page.scrollBy(0, step.toInt())
            toY = from.y
        }
        moved = Offset(toX, toY)
    }

    private fun tap() {
        val at = position(page.width.toFloat(), page.height.toFloat())
        val time = SystemClock.uptimeMillis()
        page.requestFocus()
        for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val later = if (action == MotionEvent.ACTION_UP) 50 else 0
            val touch = MotionEvent.obtain(time, time + later, action, at.x, at.y, 0)
            touch.source = InputDevice.SOURCE_TOUCHSCREEN
            page.dispatchTouchEvent(touch)
            touch.recycle()
        }
    }
}
