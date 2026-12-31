package app.obsitime.data

/**
 * "Only ring at home" without location access or Google Play: home is a Wi-Fi network you marked, known by its
 * router (the gateway address, the network and the DHCP server), which Android gives any app with no location
 * permission. The SSID would need location access all the time, and a geofence needs Play services or background
 * location, so neither is used.
 *
 * The rule leans to ringing: a missed alarm is worse than one in the wrong place. It stays quiet only when the phone
 * is on a known Wi-Fi that is not home. No Wi-Fi is "cannot tell", in the evening and in the morning, so it rings.
 */
object WakeHome {
    /** What the phone is on now. */
    sealed interface Net {
        /** On a Wi-Fi network, known by [id] ([idOf]), or with a null id when Android gave no router details. */
        data class Wifi(val id: String?) : Net
        /** Wi-Fi off or not connected. */
        data object None : Net
    }

    /**
     * One Wi-Fi network's id from its router: "192.168.1.1|192.168.1.0/24|192.168.1.1". Null without a gateway,
     * since a network with no router details cannot be told apart from any other.
     */
    fun idOf(gateway: String?, network: String?, dhcp: String?): String? {
        val g = gateway?.trim()?.removePrefix("/")?.takeIf { it.isNotEmpty() && it != "0.0.0.0" && it != "::" } ?: return null
        return listOf(g, network?.trim().orEmpty(), dhcp?.trim()?.removePrefix("/").orEmpty()).joinToString("|")
    }

    /** The same network: the gateway and the network must match; the DHCP server too when both know it. */
    fun same(a: String, b: String): Boolean {
        val x = a.split('|')
        val y = b.split('|')
        if (x.getOrNull(0) != y.getOrNull(0)) return false
        val nx = x.getOrNull(1).orEmpty()
        val ny = y.getOrNull(1).orEmpty()
        if (nx.isNotEmpty() && ny.isNotEmpty() && nx != ny) return false
        val dx = x.getOrNull(2).orEmpty()
        val dy = y.getOrNull(2).orEmpty()
        return dx.isEmpty() || dy.isEmpty() || dx == dy
    }

    fun isHome(net: Net, homes: List<String>): Boolean = net is Net.Wifi && net.id != null && homes.any { same(it, net.id) }

    /** True = home, false = away, null = cannot tell (no Wi-Fi, or a Wi-Fi with no router details). */
    fun verdict(net: Net, homes: List<String>): Boolean? = when {
        homes.isEmpty() -> null
        isHome(net, homes) -> true
        net is Net.Wifi && net.id != null -> false
        else -> null
    }

    /**
     * Ring now? Always with "Only ring at home" off or no home set. Otherwise only a known Wi-Fi that is not home
     * stays quiet; home, no Wi-Fi and a Wi-Fi with no router details ring. [eveningAway] is kept for callers and
     * no longer changes the answer: a phone with Wi-Fi off at night is not a phone away from home.
     */
    @Suppress("UNUSED_PARAMETER")
    fun shouldRing(on: Boolean, net: Net, homes: List<String>, eveningAway: Boolean = false): Boolean {
        if (!on || homes.isEmpty()) return true
        return verdict(net, homes) != false
    }

    /**
     * The evening check: away only on a known Wi-Fi that is not home. No Wi-Fi cannot tell, so the alarm stays on.
     * Coming home later still rings: the morning check finds the home Wi-Fi and that wins.
     */
    fun eveningAway(net: Net, homes: List<String>): Boolean = verdict(net, homes) == false

    /** "Wi-Fi at 192.168.1.1", the words for a saved home network. */
    fun label(id: String): String = "Wi-Fi at ${id.substringBefore('|')}"
}
