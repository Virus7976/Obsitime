package app.obsitime.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/**
 * This phone's own settings ([PhoneSettings]) in a file in the vault, `Obsi/ObsiTime/Phone settings.json` (one entry per
 * phone, so two phones never write over each other), so a new
 * phone that opens the same vault can take them in one tap ("Use the settings from your other phone?"), and so
 * Export everything carries them. Pure: the writing and the offer live in system/PhoneBackupSync.
 *
 * What never leaves the phone ([SKIP]): its name in the notes (two phones must never write the same lines), widget
 * and calendar ids that mean nothing on another phone, the ringtone's address, and the moment-to-moment state
 * (what was asked today, the alarm set now, the picture ids). The alarm's scan-code hash does go, so a new phone
 * rings for the same QR code or tag. There are no secrets or tokens in [PhoneSettings]; if one is ever added, it
 * goes in [SKIP].
 */
object PhoneBackup {
    const val PATH = "Obsi/ObsiTime/Phone settings.json"
    const val FORMAT = "obsitime-phone"
    const val VERSION = 1

    /** The learned-offer kind; each backup is declined by "new-phone:<its phone>" in the shared `declined-offers`. */
    const val OFFER = "new-phone"

    /** Changes are written this long after the last one, so a run of taps is one write. */
    const val DEBOUNCE_MS = 30_000L

    /** Fields that stay on this phone. Names must match [PhoneSettings]; a test checks each one is still there. */
    val SKIP = setOf(
        // Identity: the region name in the notes.
        "device",
        // Ids of this phone's widgets, calendars, ringtone and set pictures.
        "tasks", "oneTask", "calendarsOff", "wakeSound", "wallPicHome", "wallPicLock", "wallPicKeyHome", "wallPicKeyLock",
        // State of the moment, not a choice.
        "dismissedId", "lastStop", "nudgeStep", "gapSince", "quietDate", "focusId", "focusMinutes", "eveningSent", "onboarded",
        "cachedShared", "usualAsked", "dndByUs", "goalNudgeSent", "nudgeSnooze", "planFilled", "wakeSkip", "wakeNext", "wakeAway",
        "wakeAwayOk", "wakeSnoozed", "eveningCard", "wakeWokeAt", "notifyAsked", "wakeRang", "wakeExactSaid", "wakeFullSaid", "wakeVolSaid", "wallWanted",
        "detailsAsked", "detailsSkipped", "alongRuns", "alongDone", "freshAt", "freshBefore", "oneThingFor", "autoHeld",
    )

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true; prettyPrint = true }

    /** The settings that travel, as JSON, keys in [PhoneSettings] order. */
    fun part(p: PhoneSettings): JsonObject {
        val all = json.encodeToJsonElement(PhoneSettings.serializer(), p).jsonObject
        return JsonObject(all.filterKeys { it !in SKIP })
    }

    /** True when the settings that travel are all as a fresh install has them. */
    fun isDefault(p: PhoneSettings): Boolean = part(p) == part(PhoneSettings())

    /** The file: `{format, version, from, saved, settings}`. [from] is this install's id, [saved] an ISO time. */
    fun text(p: PhoneSettings, from: String, saved: String): String {
        val root = JsonObject(
            linkedMapOf(
                "format" to JsonPrimitive(FORMAT),
                "version" to JsonPrimitive(VERSION),
                "from" to JsonPrimitive(from),
                "saved" to JsonPrimitive(saved),
                "settings" to part(p),
            ),
        )
        return json.encodeToString(JsonObject.serializer(), root) + "\n"
    }

    /** A backup as read: which install wrote it, when, and its settings. */
    data class Read(val from: String, val saved: String, val settings: JsonObject)

    /** Reads the file; null when it is not one (or from a newer app), so a bad file never does anything. */
    fun read(text: String?): Read? {
        if (text.isNullOrBlank()) return null
        val root = runCatching { Json.parseToJsonElement(text.removePrefix("\uFEFF")).jsonObject }.getOrNull() ?: return null
        if ((root["format"] as? JsonPrimitive)?.contentOrNull != FORMAT) return null
        val v = (root["version"] as? JsonPrimitive)?.intOrNull ?: 1
        if (v > VERSION) return null
        val s = root["settings"] as? JsonObject ?: return null
        return Read(
            (root["from"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            (root["saved"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            s,
        )
    }

    /** True when the file holds the same settings that [p] would write: nothing to write. */
    fun same(p: PhoneSettings, r: Read?): Boolean = r != null && r.settings == part(p)

    // ------------------------------------------------------------ The vault file: one entry per phone

    /**
     * Every phone's backup in the vault file. The file keeps one entry per install (`phones`), so two phones on one
     * vault never write over each other's settings; a file with one phone's settings at its root (as Export
     * everything writes it) reads as that one. Bad entries are skipped.
     */
    fun readAll(text: String?): List<Read> {
        if (text.isNullOrBlank()) return emptyList()
        val root = runCatching { Json.parseToJsonElement(text.removePrefix("\uFEFF")).jsonObject }.getOrNull() ?: return emptyList()
        if ((root["format"] as? JsonPrimitive)?.contentOrNull != FORMAT) return emptyList()
        if (((root["version"] as? JsonPrimitive)?.intOrNull ?: 1) > VERSION) return emptyList()
        val phones = root["phones"] as? kotlinx.serialization.json.JsonArray ?: return listOfNotNull(read(text))
        return phones.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val s = o["settings"] as? JsonObject ?: return@mapNotNull null
            Read((o["from"] as? JsonPrimitive)?.contentOrNull.orEmpty(), (o["saved"] as? JsonPrimitive)?.contentOrNull.orEmpty(), s)
        }
    }

    /** The vault file [text] with this phone's entry ([from]) replaced by [p]'s settings; every other phone's is kept. */
    fun withPhone(text: String?, p: PhoneSettings, from: String, saved: String): String {
        val others = readAll(text).filter { it.from != from }
        val entries = (others.map { it.from to it } + (from to Read(from, saved, part(p)))).map { (_, r) ->
            JsonObject(linkedMapOf("from" to JsonPrimitive(r.from), "saved" to JsonPrimitive(r.saved), "settings" to r.settings))
        }
        val root = JsonObject(
            linkedMapOf(
                "format" to JsonPrimitive(FORMAT),
                "version" to JsonPrimitive(VERSION),
                "phones" to kotlinx.serialization.json.JsonArray(entries),
            ),
        )
        return json.encodeToString(JsonObject.serializer(), root) + "\n"
    }

    /** This install's own entry in [all], or null. */
    fun mine(all: List<Read>, myId: String): Read? = all.lastOrNull { it.from == myId }

    /** The newest entry of another install that was not declined: the one a new phone is offered. */
    fun newestOther(all: List<Read>, myId: String, declined: (String) -> Boolean): Read? =
        all.filter { it.from != myId && !declined(offerId(it.from)) }.maxByOrNull { savedKey(it.saved) }

    private fun savedKey(s: String): String =
        runCatching { java.time.OffsetDateTime.parse(s).toInstant().toString() }.getOrDefault(s)

    /** The offer id for a backup written by install [from]. */
    fun offerId(from: String): String = if (from.isBlank()) OFFER else "$OFFER:$from"

    /**
     * [current] with the backup's settings in: every travelling field the backup has, each taken on its own, so one
     * field a newer or older app wrote differently never costs the rest. What stays on the phone ([SKIP]) is kept.
     */
    fun apply(current: PhoneSettings, backup: JsonObject): PhoneSettings {
        var out = current
        val known = json.encodeToJsonElement(PhoneSettings.serializer(), current).jsonObject.keys
        for ((k, v) in backup) {
            if (k in SKIP || k !in known) continue
            out = with(out, k, v) ?: out
        }
        return out
    }

    private fun with(p: PhoneSettings, key: String, v: JsonElement): PhoneSettings? = runCatching {
        val o = json.encodeToJsonElement(PhoneSettings.serializer(), p).jsonObject
        json.decodeFromJsonElement(PhoneSettings.serializer(), JsonObject(o + (key to v)))
    }.getOrNull()

    /**
     * Whether to show the offer: a backup from another install, this phone still as new, and neither declined
     * (on any device, by its id) nor answered here.
     */
    fun offers(local: PhoneSettings, r: Read?, myId: String, declined: (String) -> Boolean, answered: Boolean): Boolean =
        r != null && r.from != myId && !answered && isDefault(local) && !declined(offerId(r.from)) && part(local) != r.settings

    /**
     * Whether this phone may write its own entry to the vault now: never while the offer of [other] (another phone's
     * entry) waits for an answer, so a new phone's fresh settings are not there first; and only when its own entry
     * ([mine]) differs. Writing never touches another phone's entry ([withPhone]).
     */
    fun mayWrite(local: PhoneSettings, mine: Read?, other: Read?, myId: String, declined: (String) -> Boolean, answered: Boolean): Boolean =
        !offers(local, other, myId, declined, answered) && !same(local, mine)
}
