package com.techtaurant.mainserver.link.application

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.net.InetAddress

@DisplayName("공인 주소만 돌려주는 이름 조회 테스트")
class PublicAddressDnsResolverTest {
    @ParameterizedTest
    @ValueSource(strings = ["8.8.8.8 172.16.0.1", "172.16.0.1 8.8.8.8", "8.8.8.8 8.8.4.4 1.1.1.1 1.0.0.1 172.16.0.1"])
    @DisplayName("이름이 가리키는 주소 가운데 하나라도 막을 주소면 거절한다")
    fun resolve_withMixedAddresses_throwsBlockedAddressException(addresses: String) {
        // Given
        val resolver = createResolver(*addresses.split(' ').toTypedArray())

        // When & Then
        assertThatThrownBy { resolver.resolve("mixed.test") }.isInstanceOf(BlockedAddressException::class.java)
    }

    @Test
    @DisplayName("이름이 가리키는 주소가 모두 공인 주소면 검사한 주소를 그대로 돌려준다")
    fun resolve_withPublicAddresses_returnsAllAddresses() {
        // Given
        val resolver = createResolver("8.8.8.8", "2606:4700::1")

        // When
        val addresses = resolver.resolve("public.test")

        // Then
        assertThat(addresses.map { it.hostAddress }).containsExactly("8.8.8.8", "2606:4700:0:0:0:0:0:1")
    }

    private fun createResolver(vararg addresses: String) =
        PublicAddressDnsResolver({ addresses.map(InetAddress::getByName) }, PublicAddressPolicy())
}
