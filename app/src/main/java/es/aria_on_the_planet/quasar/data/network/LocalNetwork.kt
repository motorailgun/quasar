package es.aria_on_the_planet.quasar.data.network

import android.content.Context
import android.net.ConnectivityManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.InetAddress

/** 端末のアドレスの 1 つと、そのサブネットのプレフィックス長 (`LinkAddress` の中身)。 */
data class Subnet(val address: InetAddress, val prefixLength: Int)

/**
 * [target] がこのサブネットの中か (先頭の [Subnet.prefixLength] ビットが同じか)。IPv4 と IPv6 は混ぜない。
 * Android 17 (targetSdk 37) では、端末と同じサブネットの相手へ繋ぐのに `ACCESS_LOCAL_NETWORK` が要る。プライベート
 * アドレスかどうかではない: エミュレーター (10.0.2.16/24) では 10.0.2.x だけが止められ、10.0.3.1・192.168.1.1・
 * 100.64.0.1・169.254.1.1・127.0.0.1 は止められなかった (権限が無いときの UDP の送信が EPERM になるかで確かめた)。
 */
fun Subnet.contains(target: InetAddress): Boolean {
    val network = address.address
    val other = target.address
    if (network.size != other.size) return false
    val length = prefixLength.coerceIn(0, network.size * 8)
    val fullBytes = length / 8
    for (i in 0 until fullBytes) {
        if (network[i] != other[i]) return false
    }
    val restBits = length % 8
    if (restBits == 0) return true
    val mask = (0xFF shl (8 - restBits)) and 0xFF
    return (network[fullBytes].toInt() and mask) == (other[fullBytes].toInt() and mask)
}

/** 今つながっているネットワーク (既定のネットワーク) での端末のアドレス。取れなければ空。 */
fun localSubnets(context: Context): List<Subnet> {
    val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return emptyList()
    val properties = connectivity.activeNetwork?.let(connectivity::getLinkProperties) ?: return emptyList()
    return properties.linkAddresses.map { Subnet(it.address, it.prefixLength) }
}

/**
 * サーバ ([serverUrl]) の名前を引いて、端末と同じサブネットのアドレスが含まれるか。引けない・[timeoutMillis] までに
 * 引けなければ `false` (権限を求めず、いつもどおり繋いで失敗させる)。DNS の問い合わせ (53 番) 自体は権限が無くても通る。
 */
suspend fun resolvesToLocalNetwork(context: Context, serverUrl: String, timeoutMillis: Long = 2_000): Boolean {
    val host = serverUrl.toHttpUrlOrNull()?.host ?: return false
    val subnets = localSubnets(context)
    if (subnets.isEmpty()) return false
    // getAllByName は止められないので、待つのだけをやめる (引き終わるまでスレッドは使われる)
    val lookup = CoroutineScope(Dispatchers.IO).async { runCatching { InetAddress.getAllByName(host) }.getOrNull() }
    val addresses = withTimeoutOrNull(timeoutMillis) { lookup.await() }
    if (addresses == null) lookup.cancel()
    return addresses.orEmpty().any { address -> subnets.any { it.contains(address) } }
}
