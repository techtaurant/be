package com.techtaurant.mainserver.link.application

import com.techtaurant.mainserver.base.IntegrationTest
import com.techtaurant.mainserver.config.PublicWebPageFetcherConfig
import com.techtaurant.mainserver.link.application.PublicWebPageFetchResult.PermanentFailure
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig
import org.springframework.test.util.ReflectionTestUtils

@DisplayName("스프링이 만드는 외부 페이지 요청기 통합 테스트")
@SpringJUnitConfig(PublicWebPageFetcherConfig::class)
class PublicWebPageFetcherIntegrationTest {
    @Autowired
    private lateinit var publicWebPageFetcher: ObjectProvider<PublicWebPageFetcher>

    @Test
    @DisplayName("스프링이 만드는 요청기는 내부 주소를 가리키는 이름을 영구 실패로 거절한다")
    fun fetch_withInternalHostName_returnsPermanentFailure() {
        // Given
        // 연결을 시도했다면 영구 실패가 아니라 연결 거절에 따른 일시 실패가 된다.
        val internalUrl = "http://localhost/"

        // When
        val result = publicWebPageFetcher.ifAvailable?.fetch(internalUrl)

        // Then
        assertThat(result).isInstanceOf(PermanentFailure::class.java)
    }

    @Test
    @DisplayName("스프링이 만드는 요청기는 공인 주소만 허용하는 규칙을 바꾸지 않고 쓴다")
    fun publicWebPageFetcher_always_usesPublicAddressPolicy() {
        // When
        val addressPolicy = ReflectionTestUtils.getField(publicWebPageFetcher.getObject(), "addressPolicy")

        // Then
        assertThat(addressPolicy).isExactlyInstanceOf(PublicAddressPolicy::class.java)
    }
}

@DisplayName("외부 페이지 요청기 설정 등록")
class PublicWebPageFetcherConfigIntegrationTest : IntegrationTest() {
    @Autowired private lateinit var config: ObjectProvider<PublicWebPageFetcherConfig>

    @Test
    @DisplayName("앱에 외부 페이지 요청기 설정이 등록된다")
    fun publicWebPageFetcherConfig_applicationContext_registersConfig() {
        // When
        val registered = config.ifAvailable

        // Then
        assertThat(registered).isNotNull()
    }
}
