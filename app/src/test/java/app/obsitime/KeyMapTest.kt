package app.obsitime

import app.obsitime.data.KeyMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyMapTest {
    @Test fun ctrlAndAKeyAsksForItsAction() {
        assertEquals("start", KeyMap.of(ctrl = true, shift = false, alt = false, key = "KEYCODE_ENTER"))
        assertEquals("start", KeyMap.of(ctrl = true, shift = false, alt = false, key = "KEYCODE_NUMPAD_ENTER"))
        assertEquals("stop", KeyMap.of(ctrl = true, shift = false, alt = false, key = "KEYCODE_S"))
        assertEquals("review", KeyMap.of(ctrl = true, shift = false, alt = false, key = "KEYCODE_2"))
        assertEquals("settings", KeyMap.of(ctrl = true, shift = false, alt = false, key = "KEYCODE_COMMA"))
        assertEquals("fold", KeyMap.of(ctrl = true, shift = false, alt = false, key = "KEYCODE_H"))
    }

    @Test fun shiftOnlyForTheSlash() {
        assertEquals("keys", KeyMap.of(ctrl = true, shift = true, alt = false, key = "KEYCODE_SLASH"))
        assertNull(KeyMap.of(ctrl = true, shift = true, alt = false, key = "KEYCODE_S"))
    }

    @Test fun otherKeysPassOn() {
        // Ctrl + C, V, A, Z belong to text boxes; no Ctrl or with Alt is never a shortcut.
        listOf("KEYCODE_C", "KEYCODE_V", "KEYCODE_A", "KEYCODE_Z").forEach { assertNull(KeyMap.of(true, false, false, it)) }
        assertNull(KeyMap.of(ctrl = false, shift = false, alt = false, key = "KEYCODE_S"))
        assertNull(KeyMap.of(ctrl = true, shift = false, alt = true, key = "KEYCODE_S"))
    }

    @Test fun everyShortcutHasItsOwnKey() {
        assertEquals(KeyMap.all.size, KeyMap.all.map { it.key }.toSet().size)
        assertEquals(KeyMap.all.size, KeyMap.all.map { it.action }.toSet().size)
    }
    /** As in Excalidraw Hotkeys: X takes a block out (D and Delete too), C marks it critical. */
    @Test fun planKeysXRemovesCMarksCritical() {
        assertEquals("remove", KeyMap.planAction(ctrl = false, alt = false, key = "KEYCODE_X"))
        assertEquals("remove", KeyMap.planAction(ctrl = false, alt = false, key = "KEYCODE_D"))
        assertEquals("remove", KeyMap.planAction(ctrl = false, alt = false, key = "KEYCODE_FORWARD_DEL"))
        assertEquals("critical", KeyMap.planAction(ctrl = false, alt = false, key = "KEYCODE_C"))
        assertEquals("undo", KeyMap.planAction(ctrl = true, alt = false, key = "KEYCODE_Z"))
        assertEquals("nextDay", KeyMap.planAction(ctrl = false, alt = false, key = "KEYCODE_RIGHT_BRACKET"))
        // Ctrl + X and Ctrl + C stay with text boxes; Alt is never a plan key.
        assertNull(KeyMap.planAction(ctrl = true, alt = false, key = "KEYCODE_X"))
        assertNull(KeyMap.planAction(ctrl = true, alt = false, key = "KEYCODE_C"))
        assertNull(KeyMap.planAction(ctrl = false, alt = true, key = "KEYCODE_X"))
        assertEquals("Take out", KeyMap.plan.first { it.shown.startsWith("X") }.what)
        assertEquals("Critical", KeyMap.plan.first { it.shown == "C" }.what)
    }
}
