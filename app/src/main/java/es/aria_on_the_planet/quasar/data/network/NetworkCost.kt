package es.aria_on_the_planet.quasar.data.network

import android.content.Context
import android.net.ConnectivityManager
import es.aria_on_the_planet.quasar.domain.model.NetworkCost

/**
 * 今のネットワークの [NetworkCost]。従量制かは `isActiveNetworkMetered` (= 既定のネットワークに `NET_CAPABILITY_NOT_METERED`
 * が無いか)、データセーバーは `restrictBackgroundStatus` が ENABLED (このアプリが対象外 = WHITELISTED なら [NetworkCost.Metered])。
 * 読むのに `ACCESS_NETWORK_STATE` が要る (インストール時に付く)。
 */
fun currentNetworkCost(context: Context): NetworkCost {
    val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return NetworkCost.Unmetered
    return when {
        !connectivity.isActiveNetworkMetered -> NetworkCost.Unmetered
        connectivity.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED -> NetworkCost.DataSaver
        else -> NetworkCost.Metered
    }
}
