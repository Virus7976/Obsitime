package app.obsitime.data

import java.security.MessageDigest
import kotlin.random.Random

/**
 * How the wake alarm is stopped (Settings › Alarm › To stop it): scan a code you saved (any QR code or barcode, like
 * a sticker in the kitchen), tap an NFC tag you saved, or just a button. Only a hash of the code is kept, so the
 * settings file never holds what the sticker says. No Android in it.
 */
object WakeMission {
    const val BUTTON = "button"
    const val CODE = "code"
    const val NFC = "nfc"
    val ALL = listOf(BUTTON, CODE, NFC)

    fun clean(v: String): String = v.takeIf { it in ALL } ?: BUTTON

    /** The hash kept for a scanned code ([CODE]) or an NFC tag's id in hex ([NFC]). */
    fun hash(kind: String, raw: String): String {
        val text = "$kind:${raw.trim()}"
        return MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    /** Does what was just scanned or tapped stop the alarm? Never with no saved code. */
    fun matches(saved: String, kind: String, raw: String): Boolean =
        saved.isNotEmpty() && raw.isNotBlank() && MessageDigest.isEqual(saved.toByteArray(), hash(kind, raw).toByteArray())

    /** An NFC tag's id as hex, the raw text [hash] takes. */
    fun hex(id: ByteArray): String = id.joinToString("") { "%02x".format(it) }

    /** The mission that really applies: a code or tag mission with nothing saved falls back to the button. */
    fun effective(mission: String, saved: String): String = clean(mission).let { if (it != BUTTON && saved.isEmpty()) BUTTON else it }

    /** "Lost the code?": a fresh 6-digit number to type, so stopping without the code takes a deliberate minute. */
    fun escapeCode(random: Random = Random.Default): String = (0 until 6).joinToString("") { random.nextInt(10).toString() }

    fun escapeOk(shown: String, typed: String): Boolean = shown.length == 6 && typed.filter { it.isDigit() } == shown

    /** Snooze is allowed now: on in Settings and fewer than [max] used for this alarm. */
    fun canSnooze(allowed: Boolean, used: Int, max: Int): Boolean = allowed && used < max.coerceAtLeast(0)
}
