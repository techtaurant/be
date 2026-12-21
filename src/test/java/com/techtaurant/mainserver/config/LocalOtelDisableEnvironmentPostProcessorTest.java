package com.techtaurant.mainserver.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.env.MockEnvironment;

class LocalOtelDisableEnvironmentPostProcessorTest {
    private final LocalOtelDisableEnvironmentPostProcessor postProcessor =
            new LocalOtelDisableEnvironmentPostProcessor();

    @Test
    @DisplayName("app.environment가 local이면 OTEL SDK와 exporter를 비활성화한다")
    void postProcessEnvironment_localEnvironment_disablesOtel() {
        // given
        MockEnvironment environment = new MockEnvironment().withProperty("app.environment", "local");

        // when
        postProcessor.postProcessEnvironment(environment, new SpringApplication());

        // then
        assertThat(environment.getProperty("otel.sdk.disabled")).isEqualTo("true");
        assertThat(environment.getProperty("otel.traces.exporter")).isEqualTo("none");
        assertThat(environment.getProperty("otel.logs.exporter")).isEqualTo("none");
    }

    @Test
    @DisplayName("app.environment가 local이 아니면 기존 OTEL 설정을 유지한다")
    void postProcessEnvironment_nonLocalEnvironment_keepsExistingOtelConfiguration() {
        // given
        MockEnvironment environment = new MockEnvironment()
                .withProperty("app.environment", "dev")
                .withProperty("otel.sdk.disabled", "false")
                .withProperty("otel.traces.exporter", "otlp")
                .withProperty("otel.logs.exporter", "otlp");

        // when
        postProcessor.postProcessEnvironment(environment, new SpringApplication());

        // then
        assertThat(environment.getProperty("otel.sdk.disabled")).isEqualTo("false");
        assertThat(environment.getProperty("otel.traces.exporter")).isEqualTo("otlp");
        assertThat(environment.getProperty("otel.logs.exporter")).isEqualTo("otlp");
    }

    @Test
    @DisplayName("spring.factories에 등록된 후처리기가 local 환경에서 자동으로 OTEL을 비활성화한다")
    void springApplication_localEnvironment_disablesOtelThroughRegisteredPostProcessor() {
        ConfigurableApplicationContext context = new SpringApplicationBuilder(TestApplication.class)
                .properties("spring.config.location=optional:classpath:/empty-application.yml", "app.environment=local")
                .web(WebApplicationType.NONE)
                .run();

        try {
            assertThat(context.getEnvironment().getProperty("otel.sdk.disabled"))
                    .isEqualTo("true");
            assertThat(context.getEnvironment().getProperty("otel.traces.exporter"))
                    .isEqualTo("none");
            assertThat(context.getEnvironment().getProperty("otel.logs.exporter"))
                    .isEqualTo("none");
        } finally {
            context.close();
        }
    }

    @Configuration(proxyBeanMethods = false)
    private static class TestApplication {}
}
