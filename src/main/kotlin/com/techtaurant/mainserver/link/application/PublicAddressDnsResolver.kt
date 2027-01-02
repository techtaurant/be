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
        return addresses.take(MAX_ADDRESSES_PER_HOST).toTypedArray()
    }

    override fun resolveCanonicalHostname(host: String): String = host

    private companion object {
        // 주소마다 연결에 2초까지 기다리므로 전체 시간 8초 안에 응답을 읽을 시간을 남긴다.
        const val MAX_ADDRESSES_PER_HOST = 3
    }
}

class BlockedAddressException(host: String) : UnknownHostException(host)
