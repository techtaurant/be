package com.techtaurant.mainserver.security.infrastructure.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.techtaurant.mainserver.security.helper.CookieHelper;
import com.techtaurant.mainserver.security.infrastructure.out.RefreshTokenStore;
import com.techtaurant.mainserver.security.jwt.JwtTokenProvider;
import com.techtaurant.mainserver.security.service.DevTestAuthService;
import com.techtaurant.mainserver.user.application.UserUniqueNameService;
import com.techtaurant.mainserver.user.infrastructure.out.UserRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

class DevTestAuthControllerConditionTest {
    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner().withUserConfiguration(TestConfiguration.class);

    @Test
    @DisplayName("app.environment가 prod이면 개발 테스트 인증 빈을 등록하지 않는다")
    void appEnvironmentProd_doesNotRegisterDevTestAuthBeans() {
        contextRunner.withPropertyValues("app.environment=prod").run(context -> {
            assertThat(context).doesNotHaveBean(DevTestAuthController.class);
            assertThat(context).doesNotHaveBean(DevTestAuthService.class);
        });
    }

    @Test
    @DisplayName("app.environment가 prod가 아니면 개발 테스트 인증 빈을 등록한다")
    void appEnvironmentNonProd_registersDevTestAuthBeans() {
        contextRunner.withPropertyValues("app.environment=dev").run(context -> {
            assertThat(context).hasSingleBean(DevTestAuthController.class);
            assertThat(context).hasSingleBean(DevTestAuthService.class);
        });
    }

    @Configuration(proxyBeanMethods = false)
    @Import({DevTestAuthController.class, DevTestAuthService.class})
    private static class TestConfiguration {
        @Bean
        public UserRepository userRepository() {
            return mock(UserRepository.class);
        }

        @Bean
        public JwtTokenProvider jwtTokenProvider() {
            return mock(JwtTokenProvider.class);
        }

        @Bean
        public CookieHelper cookieHelper() {
            return mock(CookieHelper.class);
        }

        @Bean
        public RefreshTokenStore refreshTokenStore() {
            return mock(RefreshTokenStore.class);
        }

        @Bean
        public UserUniqueNameService userUniqueNameService() {
            return mock(UserUniqueNameService.class);
        }
    }
}
