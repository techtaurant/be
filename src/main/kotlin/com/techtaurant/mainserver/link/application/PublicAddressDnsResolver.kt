package com.techtaurant.mainserver.link.application

import org.apache.hc.client5.http.DnsResolver
import java.net.InetAddress
import java.net.UnknownHostException

class PublicAddressDnsResolver(
    private val lookUpAddresses: (String) -> List<InetAddress>,
    private val addressPolicy: PublicAddressPolicy,
) : DnsResolver {
    override fun resolve(host: String): Array<InetAddress> {
        val addresses = lookUpAddresses(host)
        if (!addresses.all(addressPolicy::isAllowedAddress)) throw BlockedAddressException(host)
        return addresses.toTypedArray()
    }

    override fun resolveCanonicalHostname(host: String): String = host
}

class BlockedAddressException(host: String) : UnknownHostException(host)
