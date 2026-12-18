package com.barmo.vr.keyboard

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.barmo.vr.R

/**
 * Lightweight native virtual keyboard for VR headset / pinch-input text entry.
 */
class VirtualKeyboardController(
    private val context: Context,
    private val host: FrameLayout
) {
    var targetEditText: EditText? = null
    var onSubmit: (() -> Unit)? = null

    private val rows = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "/"),
        listOf("z", "x", "c", "v", "b", "n", "m", ".", "-", "DEL")
    )

    init {
        buildKeyboard()
    }

    private fun buildKeyboard() {
        host.removeAllViews()
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        rows.forEach { row ->
            val rowLayout = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            row.forEach { key ->
                val btn = Button(context).apply {
                    text = key
                    textSize = 11f
                    minWidth = 0
                    minimumWidth = 0
                    setPadding(16, 8, 16, 8)
                    setTextColor(context.getColor(R.color.barmo_text_primary))
                    setOnClickListener { handleKey(key) }
                }
                rowLayout.addView(btn, LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    82
                ).apply { setMargins(2, 2, 2, 2) })
            }
            column.addView(rowLayout)
        }

        val actionRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val spaceBtn = Button(context).apply {
            text = "SPACE"
            textSize = 11f
            setOnClickListener { handleKey(" ") }
        }
        val enterBtn = Button(context).apply {
            text = "GO"
            textSize = 11f
            setOnClickListener { onSubmit?.invoke() }
        }
        val hideBtn = Button(context).apply {
            text = "HIDE"
            textSize = 11f
            setOnClickListener { hide() }
        }
        actionRow.addView(spaceBtn)
        actionRow.addView(enterBtn)
        actionRow.addView(hideBtn)
        column.addView(actionRow)

        host.addView(column)
    }

    private fun handleKey(key: String) {
        val target = targetEditText ?: return
        val editable = target.text ?: return
        val start = target.selectionStart.coerceAtLeast(0)
        val end = target.selectionEnd.coerceAtLeast(start)
        if (key == "DEL") {
            if (start > 0 && start == end) {
                editable.delete(start - 1, start)
            } else if (end > start) {
                editable.delete(start, end)
            }
        } else {
            editable.replace(start, end, key)
        }
    }

    fun toggle() {
        host.visibility = if (host.visibility == View.VISIBLE) View.GONE else View.VISIBLE
    }

    fun show() {
        host.visibility = View.VISIBLE
    }

    fun hide() {
        host.visibility = View.GONE
    }
}
