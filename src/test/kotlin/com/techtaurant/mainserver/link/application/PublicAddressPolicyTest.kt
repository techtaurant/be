package com.techtaurant.mainserver.link.application

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import java.net.InetAddress

@DisplayName("연결해도 되는 주소 판단 테스트")
class PublicAddressPolicyTest {
    private val addressPolicy = PublicAddressPolicy()

    @ParameterizedTest(name = "{0} ~ {1}")
    @CsvSource(
        "0.0.0.0, 0.255.255.255, , 1.0.0.0",
        "10.0.0.0, 10.255.255.255, 9.255.255.255, 11.0.0.0",
        "100.64.0.0, 100.127.255.255, 100.63.255.255, 100.128.0.0",
        "127.0.0.0, 127.255.255.255, 126.255.255.255, 128.0.0.0",
        "169.254.0.0, 169.254.255.255, 169.253.255.255, 169.255.0.0",
        "172.16.0.0, 172.31.255.255, 172.15.255.255, 172.32.0.0",
        "192.0.0.0, 192.0.0.255, 191.255.255.255, 192.0.1.0",
        "192.0.2.0, 192.0.2.255, 192.0.1.255, 192.0.3.0",
        "192.88.99.0, 192.88.99.255, 192.88.98.255, 192.88.100.0",
        "192.168.0.0, 192.168.255.255, 192.167.255.255, 192.169.0.0",
        "198.18.0.0, 198.19.255.255, 198.17.255.255, 198.20.0.0",
        "198.51.100.0, 198.51.100.255, 198.51.99.255, 198.51.101.0",
        "203.0.113.0, 203.0.113.255, 203.0.112.255, 203.0.114.0",
        "224.0.0.0, 239.255.255.255, 223.255.255.255, ",
        "240.0.0.0, 255.255.255.255, , ",
        "::, 1fff:ffff:ffff:ffff:ffff:ffff:ffff:ffff, , 2000::",
        "2001::, 2001:1ff:ffff:ffff:ffff:ffff:ffff:ffff, 2000:ffff:ffff:ffff:ffff:ffff:ffff:ffff, 2001:200::",
        "2001:db8::, 2001:db8:ffff:ffff:ffff:ffff:ffff:ffff, 2001:db7:ffff:ffff:ffff:ffff:ffff:ffff, 2001:db9::",
        "2002::, 2002:ffff:ffff:ffff:ffff:ffff:ffff:ffff, 2001:ffff:ffff:ffff:ffff:ffff:ffff:ffff, 2003::",
        "3fff::, 3fff:fff:ffff:ffff:ffff:ffff:ffff:ffff, 3ffe:ffff:ffff:ffff:ffff:ffff:ffff:ffff, 3fff:1000::",
        "4000::, ffff:ffff:ffff:ffff:ffff:ffff:ffff:ffff, 3fff:ffff:ffff:ffff:ffff:ffff:ffff:ffff, ",
    )
    @DisplayName("막는 범위의 첫 주소와 마지막 주소는 막고 바로 바깥 주소는 허용한다")
    fun isAllowedAddress_atRangeBoundary_blocksOnlyInside(
        first: String,
        last: String,
        justBefore: String?,
        justAfter: String?,
    ) {
        // Given
        val insideAddresses = listOf(first, last)
        val outsideAddresses = listOfNotNull(justBefore, justAfter)

        // When
        val allowedAddresses = (insideAddresses + outsideAddresses).filter(::isAllowed)

        // Then
        assertThat(allowedAddresses).isEqualTo(outsideAddresses)
    }

    @ParameterizedTest
    @ValueSource(strings = ["::1", "fd00::1", "fe80::1", "::ffff:127.0.0.1", "64:ff9b::7f00:1", "2002:7f00:1::"])
    @DisplayName("내부 IPv6 주소와 내부 IPv4를 감싼 주소는 막는다")
    fun isAllowedAddress_withInternalIpv6_returnsFalse(address: String) {
        // When & Then
        assertThat(isAllowed(address)).isFalse()
    }

    @Test
    @DisplayName("공인 IPv4를 감싼 주소는 감싼 IPv4로 판단해 허용한다")
    fun isAllowedAddress_withEmbeddedPublicIpv4_returnsTrue() {
        // When & Then
        assertThat(isAllowed("64:ff9b::808:808")).isTrue()
    }

    @Test
    @DisplayName("포트는 80과 443만 허용한다")
    fun isAllowedPort_withVariousPorts_allowsOnlyWebPorts() {
        // Given
        val ports = listOf(22, 79, 80, 81, 443, 444, 5432, 8080, 8443)

        // When
        val allowedPorts = ports.filter(addressPolicy::isAllowedPort)

        // Then
        assertThat(allowedPorts).containsExactly(80, 443)
    }

    private fun isAllowed(address: String): Boolean = addressPolicy.isAllowedAddress(InetAddress.getByName(address))
}
