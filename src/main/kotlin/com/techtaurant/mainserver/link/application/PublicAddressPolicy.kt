package com.techtaurant.mainserver.link.application

import java.math.BigInteger
import java.net.InetAddress

open class PublicAddressPolicy {
    open fun isAllowedAddress(address: InetAddress): Boolean {
        val bytes = address.address
        if (bytes.size == IPV4_BYTES) return BLOCKED_IPV4_RANGES.none { it.contains(bytes) }
        if (IPV4_EMBEDDING_RANGES.any { it.contains(bytes) }) {
            return isAllowedAddress(InetAddress.getByAddress(bytes.takeLast(IPV4_BYTES).toByteArray()))
        }
        return GLOBAL_IPV6_RANGE.contains(bytes) && BLOCKED_IPV6_RANGES.none { it.contains(bytes) }
    }

    open fun isAllowedPort(port: Int): Boolean = port in ALLOWED_PORTS

    private class AddressRange(cidr: String) {
        private val firstAddress = InetAddress.getByName(cidr.substringBefore('/')).address
        private val hostBits = firstAddress.size * Byte.SIZE_BITS - cidr.substringAfter('/').toInt()
        private val networkPrefix = networkPrefixOf(firstAddress)

        fun contains(address: ByteArray): Boolean = address.size == firstAddress.size && networkPrefixOf(address) == networkPrefix

        private fun networkPrefixOf(address: ByteArray): BigInteger = BigInteger(1, address).shiftRight(hostBits)
    }

    private companion object {
        const val IPV4_BYTES = 4
        val ALLOWED_PORTS = setOf(80, 443)
        val BLOCKED_IPV4_RANGES =
            listOf(
                "0.0.0.0/8",
                "10.0.0.0/8",
                "100.64.0.0/10",
                "127.0.0.0/8",
                "169.254.0.0/16",
                "172.16.0.0/12",
                "192.0.0.0/24",
                "192.0.2.0/24",
                "192.88.99.0/24",
                "192.168.0.0/16",
                "198.18.0.0/15",
                "198.51.100.0/24",
                "203.0.113.0/24",
                "224.0.0.0/4",
                "240.0.0.0/4",
            ).map(::AddressRange)
        val GLOBAL_IPV6_RANGE = AddressRange("2000::/3")
        val BLOCKED_IPV6_RANGES = listOf("2001::/23", "2001:db8::/32", "2002::/16", "3fff::/20").map(::AddressRange)

        // ::ffff:0:0/96은 Java가 IPv4 주소로 바꿔 주므로 NAT64 범위만 직접 풀면 된다.
        val IPV4_EMBEDDING_RANGES = listOf(AddressRange("64:ff9b::/96"))
    }
}
