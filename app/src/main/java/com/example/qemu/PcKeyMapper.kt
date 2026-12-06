package com.example.qemu

import android.view.KeyEvent

data class PcKeySpec(
    val id: String,
    val label: String,
    val qKeyCode: String,
    val x11KeySym: Int,
    val isModifier: Boolean = false,
    val weight: Float = 1f,
)

/**
 * Complete PC keyboard mapping supporting:
 * - QMP `input-send-event` QKeyCode identifiers (UEFI Boot Manager, BIOS, Windows installer, desktop)
 * - RFB/VNC X11 keysyms (0xFFxx special keys + ASCII)
 * - Physical external USB / Bluetooth Android KeyEvent translation
 */
object PcKeyMapper {

    val functionRow: List<PcKeySpec> = listOf(
        PcKeySpec("esc", "Esc", "esc", 0xFF1B, weight = 1.2f),
        PcKeySpec("f1", "F1", "f1", 0xFFBE),
        PcKeySpec("f2", "F2", "f2", 0xFFBF),
        PcKeySpec("f3", "F3", "f3", 0xFFC0),
        PcKeySpec("f4", "F4", "f4", 0xFFC1),
        PcKeySpec("f5", "F5", "f5", 0xFFC2),
        PcKeySpec("f6", "F6", "f6", 0xFFC3),
        PcKeySpec("f7", "F7", "f7", 0xFFC4),
        PcKeySpec("f8", "F8", "f8", 0xFFC5),
        PcKeySpec("f9", "F9", "f9", 0xFFC6),
        PcKeySpec("f10", "F10", "f10", 0xFFC7),
        PcKeySpec("f11", "F11", "f11", 0xFFC8),
        PcKeySpec("f12", "F12", "f12", 0xFFC9),
        PcKeySpec("del", "Del", "delete", 0xFFFF, weight = 1.2f),
    )

    val numberRow: List<PcKeySpec> = listOf(
        PcKeySpec("1", "1", "1", '1'.code),
        PcKeySpec("2", "2", "2", '2'.code),
        PcKeySpec("3", "3", "3", '3'.code),
        PcKeySpec("4", "4", "4", '4'.code),
        PcKeySpec("5", "5", "5", '5'.code),
        PcKeySpec("6", "6", "6", '6'.code),
        PcKeySpec("7", "7", "7", '7'.code),
        PcKeySpec("8", "8", "8", '8'.code),
        PcKeySpec("9", "9", "9", '9'.code),
        PcKeySpec("0", "0", "0", '0'.code),
        PcKeySpec("minus", "-", "minus", '-'.code),
        PcKeySpec("equal", "=", "equal", '='.code),
        PcKeySpec("bksp", "⌫", "backspace", 0xFF08, weight = 1.6f),
    )

    val topAlphaRow: List<PcKeySpec> = listOf(
        PcKeySpec("tab", "Tab", "tab", 0xFF09, weight = 1.3f),
        PcKeySpec("q", "Q", "q", 'q'.code),
        PcKeySpec("w", "W", "w", 'w'.code),
        PcKeySpec("e", "E", "e", 'e'.code),
        PcKeySpec("r", "R", "r", 'r'.code),
        PcKeySpec("t", "T", "t", 't'.code),
        PcKeySpec("y", "Y", "y", 'y'.code),
        PcKeySpec("u", "U", "u", 'u'.code),
        PcKeySpec("i", "I", "i", 'i'.code),
        PcKeySpec("o", "O", "o", 'o'.code),
        PcKeySpec("p", "P", "p", 'p'.code),
        PcKeySpec("slash", "/", "slash", '/'.code),
    )

    val homeAlphaRow: List<PcKeySpec> = listOf(
        PcKeySpec("a", "A", "a", 'a'.code),
        PcKeySpec("s", "S", "s", 's'.code),
        PcKeySpec("d", "D", "d", 'd'.code),
        PcKeySpec("f", "F", "f", 'f'.code),
        PcKeySpec("g", "G", "g", 'g'.code),
        PcKeySpec("h", "H", "h", 'h'.code),
        PcKeySpec("j", "J", "j", 'j'.code),
        PcKeySpec("k", "K", "k", 'k'.code),
        PcKeySpec("l", "L", "l", 'l'.code),
        PcKeySpec("colon", ":", "semicolon", ';'.code),
        PcKeySpec("enter", "Enter", "ret", 0xFF0D, weight = 1.8f),
    )

    val bottomAlphaRow: List<PcKeySpec> = listOf(
        PcKeySpec("shift", "Shift", "shift", 0xFFE1, isModifier = true, weight = 1.5f),
        PcKeySpec("z", "Z", "z", 'z'.code),
        PcKeySpec("x", "X", "x", 'x'.code),
        PcKeySpec("c", "C", "c", 'c'.code),
        PcKeySpec("v", "V", "v", 'v'.code),
        PcKeySpec("b", "B", "b", 'b'.code),
        PcKeySpec("n", "N", "n", 'n'.code),
        PcKeySpec("m", "M", "m", 'm'.code),
        PcKeySpec("dot", ".", "dot", '.'.code),
        PcKeySpec("up", "↑", "up", 0xFF52),
    )

    val controlRow: List<PcKeySpec> = listOf(
        PcKeySpec("ctrl", "Ctrl", "ctrl", 0xFFE3, isModifier = true, weight = 1.2f),
        PcKeySpec("win", "Win", "meta_l", 0xFFEB, isModifier = true, weight = 1.2f),
        PcKeySpec("alt", "Alt", "alt", 0xFFE9, isModifier = true, weight = 1.2f),
        PcKeySpec("space", "Space", "spc", ' '.code, weight = 3.4f),
        PcKeySpec("left", "←", "left", 0xFF51),
        PcKeySpec("down", "↓", "down", 0xFF54),
        PcKeySpec("right", "→", "right", 0xFF53),
    )

    val allKeys: Map<String, PcKeySpec> = (
        functionRow + numberRow + topAlphaRow + homeAlphaRow + bottomAlphaRow + controlRow
        ).associateBy { it.id }

    fun fromAndroidKeyCode(keyCode: Int): PcKeySpec? = when (keyCode) {
        KeyEvent.KEYCODE_ESCAPE -> allKeys["esc"]
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> allKeys["enter"]
        KeyEvent.KEYCODE_DEL -> allKeys["bksp"]
        KeyEvent.KEYCODE_FORWARD_DEL -> allKeys["del"]
        KeyEvent.KEYCODE_TAB -> allKeys["tab"]
        KeyEvent.KEYCODE_SPACE -> allKeys["space"]
        KeyEvent.KEYCODE_DPAD_UP -> allKeys["up"]
        KeyEvent.KEYCODE_DPAD_DOWN -> allKeys["down"]
        KeyEvent.KEYCODE_DPAD_LEFT -> allKeys["left"]
        KeyEvent.KEYCODE_DPAD_RIGHT -> allKeys["right"]
        KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> allKeys["ctrl"]
        KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> allKeys["alt"]
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> allKeys["shift"]
        KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT -> allKeys["win"]
        KeyEvent.KEYCODE_F1 -> allKeys["f1"]
        KeyEvent.KEYCODE_F2 -> allKeys["f2"]
        KeyEvent.KEYCODE_F3 -> allKeys["f3"]
        KeyEvent.KEYCODE_F4 -> allKeys["f4"]
        KeyEvent.KEYCODE_F5 -> allKeys["f5"]
        KeyEvent.KEYCODE_F6 -> allKeys["f6"]
        KeyEvent.KEYCODE_F7 -> allKeys["f7"]
        KeyEvent.KEYCODE_F8 -> allKeys["f8"]
        KeyEvent.KEYCODE_F9 -> allKeys["f9"]
        KeyEvent.KEYCODE_F10 -> allKeys["f10"]
        KeyEvent.KEYCODE_F11 -> allKeys["f11"]
        KeyEvent.KEYCODE_F12 -> allKeys["f12"]
        KeyEvent.KEYCODE_MINUS -> allKeys["minus"]
        KeyEvent.KEYCODE_EQUALS -> allKeys["equal"]
        KeyEvent.KEYCODE_PERIOD -> allKeys["dot"]
        KeyEvent.KEYCODE_SLASH -> allKeys["slash"]
        KeyEvent.KEYCODE_SEMICOLON -> allKeys["colon"]
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
            val digit = ('0'.code + (keyCode - KeyEvent.KEYCODE_0)).toChar().toString()
            allKeys[digit]
        }
        in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> {
            val ch = ('a'.code + (keyCode - KeyEvent.KEYCODE_A)).toChar().toString()
            allKeys[ch]
        }
        else -> null
    }
}
