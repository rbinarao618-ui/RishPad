package com.example.uhid

import android.view.KeyEvent

object HidKeyCodes {
    // Modifier bitmasks (HID Boot/Standard Keyboard Byte 0)
    const val MOD_LEFT_CTRL = 0x01
    const val MOD_LEFT_SHIFT = 0x02
    const val MOD_LEFT_ALT = 0x04
    const val MOD_LEFT_META = 0x08
    const val MOD_RIGHT_CTRL = 0x10
    const val MOD_RIGHT_SHIFT = 0x20
    const val MOD_RIGHT_ALT = 0x40
    const val MOD_RIGHT_META = 0x80

    // USB HID Usage Page 0x07 Keycodes
    const val KEY_NONE = 0x00
    const val KEY_A = 0x04
    const val KEY_B = 0x05
    const val KEY_C = 0x06
    const val KEY_D = 0x07
    const val KEY_E = 0x08
    const val KEY_F = 0x09
    const val KEY_G = 0x0A
    const val KEY_H = 0x0B
    const val KEY_I = 0x0C
    const val KEY_J = 0x0D
    const val KEY_K = 0x0E
    const val KEY_L = 0x0F
    const val KEY_M = 0x10
    const val KEY_N = 0x11
    const val KEY_O = 0x12
    const val KEY_P = 0x13
    const val KEY_Q = 0x14
    const val KEY_R = 0x15
    const val KEY_S = 0x16
    const val KEY_T = 0x17
    const val KEY_U = 0x18
    const val KEY_V = 0x19
    const val KEY_W = 0x1A
    const val KEY_X = 0x1B
    const val KEY_Y = 0x1C
    const val KEY_Z = 0x1D

    const val KEY_1 = 0x1E
    const val KEY_2 = 0x1F
    const val KEY_3 = 0x20
    const val KEY_4 = 0x21
    const val KEY_5 = 0x22
    const val KEY_6 = 0x23
    const val KEY_7 = 0x24
    const val KEY_8 = 0x25
    const val KEY_9 = 0x26
    const val KEY_0 = 0x27

    const val KEY_ENTER = 0x28
    const val KEY_ESC = 0x29
    const val KEY_BACKSPACE = 0x2A
    const val KEY_TAB = 0x2B
    const val KEY_SPACE = 0x2C
    const val KEY_MINUS = 0x2D
    const val KEY_EQUAL = 0x2E
    const val KEY_LEFT_BRACE = 0x2F
    const val KEY_RIGHT_BRACE = 0x30
    const val KEY_BACKSLASH = 0x31
    const val KEY_SEMICOLON = 0x33
    const val KEY_APOSTROPHE = 0x34
    const val KEY_GRAVE = 0x35
    const val KEY_COMMA = 0x36
    const val KEY_DOT = 0x37
    const val KEY_SLASH = 0x38

    const val KEY_F1 = 0x3A
    const val KEY_F2 = 0x3B
    const val KEY_F3 = 0x3C
    const val KEY_F4 = 0x3D
    const val KEY_F5 = 0x3E
    const val KEY_F6 = 0x3F
    const val KEY_F7 = 0x40
    const val KEY_F8 = 0x41
    const val KEY_F9 = 0x42
    const val KEY_F10 = 0x43
    const val KEY_F11 = 0x44
    const val KEY_F12 = 0x45

    const val KEY_HOME = 0x4A
    const val KEY_PAGE_UP = 0x4B
    const val KEY_DELETE = 0x4C
    const val KEY_END = 0x4D
    const val KEY_PAGE_DOWN = 0x4E
    const val KEY_RIGHT = 0x4F
    const val KEY_LEFT = 0x50
    const val KEY_DOWN = 0x51
    const val KEY_UP = 0x52

    data class HidKeyStroke(
        val usageCode: Int,
        val modifierMask: Int = 0,
        val label: String
    )

    fun fromChar(ch: Char): HidKeyStroke? {
        return when (ch) {
            in 'a'..'z' -> HidKeyStroke(KEY_A + (ch - 'a'), 0, ch.toString())
            in 'A'..'Z' -> HidKeyStroke(KEY_A + (ch - 'A'), MOD_LEFT_SHIFT, ch.toString())
            in '1'..'9' -> HidKeyStroke(KEY_1 + (ch - '1'), 0, ch.toString())
            '0' -> HidKeyStroke(KEY_0, 0, "0")
            '\n' -> HidKeyStroke(KEY_ENTER, 0, "ENTER")
            '\t' -> HidKeyStroke(KEY_TAB, 0, "TAB")
            ' ' -> HidKeyStroke(KEY_SPACE, 0, "SPACE")
            '-' -> HidKeyStroke(KEY_MINUS, 0, "-")
            '_' -> HidKeyStroke(KEY_MINUS, MOD_LEFT_SHIFT, "_")
            '=' -> HidKeyStroke(KEY_EQUAL, 0, "=")
            '+' -> HidKeyStroke(KEY_EQUAL, MOD_LEFT_SHIFT, "+")
            '[' -> HidKeyStroke(KEY_LEFT_BRACE, 0, "[")
            '{' -> HidKeyStroke(KEY_LEFT_BRACE, MOD_LEFT_SHIFT, "{")
            ']' -> HidKeyStroke(KEY_RIGHT_BRACE, 0, "]")
            '}' -> HidKeyStroke(KEY_RIGHT_BRACE, MOD_LEFT_SHIFT, "}")
            '\\' -> HidKeyStroke(KEY_BACKSLASH, 0, "\\")
            '|' -> HidKeyStroke(KEY_BACKSLASH, MOD_LEFT_SHIFT, "|")
            ';' -> HidKeyStroke(KEY_SEMICOLON, 0, ";")
            ':' -> HidKeyStroke(KEY_SEMICOLON, MOD_LEFT_SHIFT, ":")
            '\'' -> HidKeyStroke(KEY_APOSTROPHE, 0, "'")
            '"' -> HidKeyStroke(KEY_APOSTROPHE, MOD_LEFT_SHIFT, "\"")
            '`' -> HidKeyStroke(KEY_GRAVE, 0, "`")
            '~' -> HidKeyStroke(KEY_GRAVE, MOD_LEFT_SHIFT, "~")
            ',' -> HidKeyStroke(KEY_COMMA, 0, ",")
            '<' -> HidKeyStroke(KEY_COMMA, MOD_LEFT_SHIFT, "<")
            '.' -> HidKeyStroke(KEY_DOT, 0, ".")
            '>' -> HidKeyStroke(KEY_DOT, MOD_LEFT_SHIFT, ">")
            '/' -> HidKeyStroke(KEY_SLASH, 0, "/")
            '?' -> HidKeyStroke(KEY_SLASH, MOD_LEFT_SHIFT, "?")
            '!' -> HidKeyStroke(KEY_1, MOD_LEFT_SHIFT, "!")
            '@' -> HidKeyStroke(KEY_2, MOD_LEFT_SHIFT, "@")
            '#' -> HidKeyStroke(KEY_3, MOD_LEFT_SHIFT, "#")
            '$' -> HidKeyStroke(KEY_4, MOD_LEFT_SHIFT, "$")
            '%' -> HidKeyStroke(KEY_5, MOD_LEFT_SHIFT, "%")
            '^' -> HidKeyStroke(KEY_6, MOD_LEFT_SHIFT, "^")
            '&' -> HidKeyStroke(KEY_7, MOD_LEFT_SHIFT, "&")
            '*' -> HidKeyStroke(KEY_8, MOD_LEFT_SHIFT, "*")
            '(' -> HidKeyStroke(KEY_9, MOD_LEFT_SHIFT, "(")
            ')' -> HidKeyStroke(KEY_0, MOD_LEFT_SHIFT, ")")
            else -> null
        }
    }

    fun toAndroidKeyCode(usageCode: Int): Int = when (usageCode) {
        in KEY_A..KEY_Z -> KeyEvent.KEYCODE_A + (usageCode - KEY_A)
        in KEY_1..KEY_9 -> KeyEvent.KEYCODE_1 + (usageCode - KEY_1)
        KEY_0 -> KeyEvent.KEYCODE_0
        KEY_ENTER -> KeyEvent.KEYCODE_ENTER
        KEY_ESC -> KeyEvent.KEYCODE_ESCAPE
        KEY_BACKSPACE -> KeyEvent.KEYCODE_DEL
        KEY_TAB -> KeyEvent.KEYCODE_TAB
        KEY_SPACE -> KeyEvent.KEYCODE_SPACE
        KEY_MINUS -> KeyEvent.KEYCODE_MINUS
        KEY_EQUAL -> KeyEvent.KEYCODE_EQUALS
        KEY_LEFT_BRACE -> KeyEvent.KEYCODE_LEFT_BRACKET
        KEY_RIGHT_BRACE -> KeyEvent.KEYCODE_RIGHT_BRACKET
        KEY_BACKSLASH -> KeyEvent.KEYCODE_BACKSLASH
        KEY_SEMICOLON -> KeyEvent.KEYCODE_SEMICOLON
        KEY_APOSTROPHE -> KeyEvent.KEYCODE_APOSTROPHE
        KEY_GRAVE -> KeyEvent.KEYCODE_GRAVE
        KEY_COMMA -> KeyEvent.KEYCODE_COMMA
        KEY_DOT -> KeyEvent.KEYCODE_PERIOD
        KEY_SLASH -> KeyEvent.KEYCODE_SLASH
        KEY_DELETE -> KeyEvent.KEYCODE_FORWARD_DEL
        KEY_RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
        KEY_LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
        KEY_DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
        KEY_UP -> KeyEvent.KEYCODE_DPAD_UP
        KEY_HOME -> KeyEvent.KEYCODE_MOVE_HOME
        KEY_END -> KeyEvent.KEYCODE_MOVE_END
        KEY_PAGE_UP -> KeyEvent.KEYCODE_PAGE_UP
        KEY_PAGE_DOWN -> KeyEvent.KEYCODE_PAGE_DOWN
        in KEY_F1..KEY_F12 -> KeyEvent.KEYCODE_F1 + (usageCode - KEY_F1)
        else -> KeyEvent.KEYCODE_UNKNOWN
    }

    fun toAndroidMetaState(modifierMask: Int): Int {
        var meta = 0
        if (modifierMask and (MOD_LEFT_CTRL or MOD_RIGHT_CTRL) != 0) {
            meta = meta or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        }
        if (modifierMask and (MOD_LEFT_SHIFT or MOD_RIGHT_SHIFT) != 0) {
            meta = meta or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        }
        if (modifierMask and (MOD_LEFT_ALT or MOD_RIGHT_ALT) != 0) {
            meta = meta or KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        }
        if (modifierMask and (MOD_LEFT_META or MOD_RIGHT_META) != 0) {
            meta = meta or KeyEvent.META_META_ON or KeyEvent.META_META_LEFT_ON
        }
        return meta
    }

    fun usageName(usageCode: Int): String = when (usageCode) {
        KEY_NONE -> "NONE"
        in KEY_A..KEY_Z -> ('A' + (usageCode - KEY_A)).toString()
        in KEY_1..KEY_9 -> ('1' + (usageCode - KEY_1)).toString()
        KEY_0 -> "0"
        KEY_ENTER -> "ENTER"
        KEY_ESC -> "ESC"
        KEY_BACKSPACE -> "BKSP"
        KEY_TAB -> "TAB"
        KEY_SPACE -> "SPACE"
        KEY_MINUS -> "-"
        KEY_EQUAL -> "="
        KEY_LEFT_BRACE -> "["
        KEY_RIGHT_BRACE -> "]"
        KEY_BACKSLASH -> "\\"
        KEY_SEMICOLON -> ";"
        KEY_APOSTROPHE -> "'"
        KEY_GRAVE -> "`"
        KEY_COMMA -> ","
        KEY_DOT -> "."
        KEY_SLASH -> "/"
        KEY_DELETE -> "DEL"
        KEY_RIGHT -> "RIGHT"
        KEY_LEFT -> "LEFT"
        KEY_DOWN -> "DOWN"
        KEY_UP -> "UP"
        KEY_HOME -> "HOME"
        KEY_END -> "END"
        KEY_PAGE_UP -> "PGUP"
        KEY_PAGE_DOWN -> "PGDN"
        in KEY_F1..KEY_F12 -> "F${usageCode - KEY_F1 + 1}"
        else -> "0x%02X".format(usageCode)
    }

    fun modifierLabel(mask: Int): String {
        if (mask == 0) return "NONE"
        val parts = mutableListOf<String>()
        if (mask and (MOD_LEFT_CTRL or MOD_RIGHT_CTRL) != 0) parts += "CTRL"
        if (mask and (MOD_LEFT_SHIFT or MOD_RIGHT_SHIFT) != 0) parts += "SHIFT"
        if (mask and (MOD_LEFT_ALT or MOD_RIGHT_ALT) != 0) parts += "ALT"
        if (mask and (MOD_LEFT_META or MOD_RIGHT_META) != 0) parts += "META"
        return parts.joinToString("+")
    }

    fun displayCharFor(usageCode: Int, modifierMask: Int): Char? {
        val shifted = (modifierMask and (MOD_LEFT_SHIFT or MOD_RIGHT_SHIFT)) != 0
        return when (usageCode) {
            in KEY_A..KEY_Z -> {
                val base = 'a' + (usageCode - KEY_A)
                if (shifted) base.uppercaseChar() else base
            }
            KEY_1 -> if (shifted) '!' else '1'
            KEY_2 -> if (shifted) '@' else '2'
            KEY_3 -> if (shifted) '#' else '3'
            KEY_4 -> if (shifted) '$' else '4'
            KEY_5 -> if (shifted) '%' else '5'
            KEY_6 -> if (shifted) '^' else '6'
            KEY_7 -> if (shifted) '&' else '7'
            KEY_8 -> if (shifted) '*' else '8'
            KEY_9 -> if (shifted) '(' else '9'
            KEY_0 -> if (shifted) ')' else '0'
            KEY_MINUS -> if (shifted) '_' else '-'
            KEY_EQUAL -> if (shifted) '+' else '='
            KEY_LEFT_BRACE -> if (shifted) '{' else '['
            KEY_RIGHT_BRACE -> if (shifted) '}' else ']'
            KEY_BACKSLASH -> if (shifted) '|' else '\\'
            KEY_SEMICOLON -> if (shifted) ':' else ';'
            KEY_APOSTROPHE -> if (shifted) '"' else '\''
            KEY_GRAVE -> if (shifted) '~' else '`'
            KEY_COMMA -> if (shifted) '<' else ','
            KEY_DOT -> if (shifted) '>' else '.'
            KEY_SLASH -> if (shifted) '?' else '/'
            else -> null
        }
    }
}
