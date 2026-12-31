package app.obsitime.system

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.NetworkCapabilities
import android.os.Build
import app.obsitime.data.WakeHome
import java.net.Inet4Address

/**
 * The Wi-Fi the phone is on, as [WakeHome.Net], from the network's router details (ACCESS_NETWORK_STATE only, no
 * location). Never throws: anything Android will not say reads as "cannot tell".
 */
object WakeNet {
    fun now(context: Context): WakeHome.Net = runCatching { read(context) }.getOrDefault(WakeHome.Net.None)

    @Suppress("DEPRECATION")
    private fun read(context: Context): WakeHome.Net {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return WakeHome.Net.None
        val wifi = cm.allNetworks.firstOrNull { n ->
            cm.getNetworkCapabilities(n)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        } ?: return WakeHome.Net.None
        val lp = cm.getLinkProperties(wifi) ?: return WakeHome.Net.Wifi(null)
        return WakeHome.Net.Wifi(idOf(lp))
    }

    private fun idOf(lp: LinkProperties): String? {
        val route = lp.routes.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address } ?: lp.routes.firstOrNull { it.isDefaultRoute }
        val gateway = route?.gateway?.hostAddress
        val v4 = lp.linkAddresses.firstOrNull { it.address is Inet4Address }
        val network = v4?.let { la ->
            val bytes = la.address.address
            val bits = la.prefixLength
            val mask = if (bits <= 0) 0 else (-1 shl (32 - bits))
            val ip = bytes.fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 0xff) } and mask
            "${(ip ushr 24) and 0xff}.${(ip ushr 16) and 0xff}.${(ip ushr 8) and 0xff}.${ip and 0xff}/$bits"
        }
        val dhcp = if (Build.VERSION.SDK_INT >= 30) lp.dhcpServerAddress?.hostAddress else null
        return WakeHome.idOf(gateway, network, dhcp)
    }
}
