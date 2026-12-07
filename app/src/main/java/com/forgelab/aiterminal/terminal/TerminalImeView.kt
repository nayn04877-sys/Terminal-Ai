package com.forgelab.aiterminal.terminal

import android.content.Context
import android.text.InputType
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager

/**
 * Native Android View providing genuine InputConnection / IME integration and physical
 * hardware keyboard dispatch for the live PTY terminal.
 *
 * Root-cause fix: Compose's SelectionContainer + singleLine BasicTextField previously failed
 * to request focus and invoke InputMethodManager when tapping the terminal area. This view
 * explicitly acts as a text editor, responds to taps with requestFocus + showSoftInput, and
 * forwards every IME commit, backspace, enter, Ctrl/Alt modifier, and hardware key directly
 * into the PTY stream.
 */
class TerminalImeView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    interface KeySink {
        fun onTextInput(text: String)
        fun onBackspace()
        fun onEnter()
        fun onControlSequence(sequence: String)
        fun onSpecialKey(keyCode: Int, ctrl: Boolean, alt: Boolean)
    }

    var keySink: KeySink? = null
    var ctrlModifierArmed: Boolean = false
    var altModifierArmed: Boolean = false
    var onModifierConsumed: (() -> Unit)? = null

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        isClickable = true
        contentDescription = "Terminal Keyboard Input Surface"
    }

    fun showKeyboard() {
        isFocusable = true
        isFocusableInTouchMode = true
        requestFocus()
        post {
            if (!isAttachedToWindow || !hasWindowFocus() || !hasFocus()) return@post
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_UP) {
            showKeyboard()
        }
        return super.onTouchEvent(event)
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_ACTION_NONE
        return TerminalInputConnection(this)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val ctrl = ctrlModifierArmed || event.isCtrlPressed
        val alt = altModifierArmed || event.isAltPressed

        when (keyCode) {
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                keySink?.onEnter()
                return true
            }
            KeyEvent.KEYCODE_DEL -> {
                keySink?.onBackspace()
                return true
            }
            KeyEvent.KEYCODE_TAB,
            KeyEvent.KEYCODE_ESCAPE,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_MOVE_HOME,
            KeyEvent.KEYCODE_MOVE_END,
            KeyEvent.KEYCODE_PAGE_UP,
            KeyEvent.KEYCODE_PAGE_DOWN,
            KeyEvent.KEYCODE_FORWARD_DEL -> {
                keySink?.onSpecialKey(keyCode, ctrl, alt)
                consumeArmedModifiers()
                return true
            }
        }

        val unicode = event.getUnicodeChar(event.metaState and KeyEvent.META_CTRL_MASK.inv())
        if (unicode > 0) {
            val ch = unicode.toChar()
            dispatchCharacterWithModifiers(ch, ctrl, alt)
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun dispatchCharacterWithModifiers(ch: Char, ctrl: Boolean, alt: Boolean) {
        when {
            ctrl -> {
                val upper = ch.uppercaseChar()
                if (upper in '@'..'_' || upper in 'A'..'Z') {
                    val ctrlByte = (upper.code and 0x1F).toChar().toString()
                    keySink?.onControlSequence(ctrlByte)
                } else {
                    keySink?.onTextInput(ch.toString())
                }
                consumeArmedModifiers()
            }
            alt -> {
                keySink?.onControlSequence("\u001b$ch")
                consumeArmedModifiers()
            }
            else -> keySink?.onTextInput(ch.toString())
        }
    }

    private fun consumeArmedModifiers() {
        if (ctrlModifierArmed || altModifierArmed) {
            ctrlModifierArmed = false
            altModifierArmed = false
            onModifierConsumed?.invoke()
        }
    }

    private inner class TerminalInputConnection(targetView: View) : BaseInputConnection(targetView, false) {
        private var composingText = ""

        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            val str = text?.toString().orEmpty().ifEmpty { composingText }
            composingText = ""
            if (str.isNotEmpty()) {
                for (ch in str) {
                    when (ch) {
                        '\n', '\r' -> keySink?.onEnter()
                        else -> dispatchCharacterWithModifiers(ch, ctrlModifierArmed, altModifierArmed)
                    }
                }
            }
            return true
        }

        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
            composingText = text?.toString().orEmpty()
            return true
        }

        override fun finishComposingText(): Boolean {
            val str = composingText
            composingText = ""
            if (str.isNotEmpty()) keySink?.onTextInput(str)
            return true
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            if (composingText.isNotEmpty()) {
                composingText = composingText.dropLast(beforeLength.coerceAtMost(composingText.length))
            } else {
                repeat(beforeLength.coerceAtLeast(0)) {
                    keySink?.onBackspace()
                }
            }
            return true
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean {
            if (event.action == KeyEvent.ACTION_DOWN) {
                return this@TerminalImeView.onKeyDown(event.keyCode, event)
            }
            return super.sendKeyEvent(event)
        }
    }
}
