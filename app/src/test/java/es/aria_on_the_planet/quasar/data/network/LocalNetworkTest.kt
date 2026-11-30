package es.aria_on_the_planet.quasar.data.network

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class LocalNetworkTest {
    // 名前を引かないよう、数値のアドレスだけを渡す
    private fun subnet(address: String, prefixLength: Int) = Subnet(InetAddress.getByName(address), prefixLength)
    private fun Subnet.has(address: String) = contains(InetAddress.getByName(address))

    @Test
    fun sameIpv4SubnetIsLocal() {
        // エミュレーター (10.0.2.16/24) で止められた相手
        val emulator = subnet("10.0.2.16", 24)
        assertTrue(emulator.has("10.0.2.2"))
        assertTrue(emulator.has("10.0.2.3"))
        assertTrue(emulator.has("10.0.2.200"))
    }

    @Test
    fun otherPrivateSubnetsAreNotLocal() {
        // エミュレーターで止められなかった相手
        val emulator = subnet("10.0.2.16", 24)
        assertFalse(emulator.has("10.0.3.1"))
        assertFalse(emulator.has("192.168.1.1"))
        assertFalse(emulator.has("100.64.0.1"))
        assertFalse(emulator.has("169.254.1.1"))
        assertFalse(emulator.has("127.0.0.1"))
        assertFalse(emulator.has("8.8.8.8"))
    }

    @Test
    fun prefixNotOnByteBoundary() {
        val home = subnet("192.168.1.20", 23)
        assertTrue(home.has("192.168.0.1"))
        assertTrue(home.has("192.168.1.255"))
        assertFalse(home.has("192.168.2.1"))
    }

    @Test
    fun ipv6Subnet() {
        val home = subnet("2001:db8:1:2::10", 64)
        assertTrue(home.has("2001:db8:1:2::1"))
        assertTrue(home.has("2001:db8:1:2:ffff:ffff:ffff:ffff"))
        assertFalse(home.has("2001:db8:1:3::1"))
    }

    @Test
    fun familiesDoNotMix() {
        assertFalse(subnet("10.0.2.16", 24).has("::1"))
        assertFalse(subnet("fe80::1", 64).has("10.0.2.2"))
    }

    @Test
    fun ipv4MappedIpv6IsTreatedAsIpv4() {
        // Java は ::ffff:a.b.c.d を IPv4 のアドレスとして返す
        assertTrue(subnet("192.168.1.20", 24).has("::ffff:192.168.1.1"))
    }
}
