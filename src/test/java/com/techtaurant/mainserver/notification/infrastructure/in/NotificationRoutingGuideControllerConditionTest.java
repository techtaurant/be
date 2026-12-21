package com.techtaurant.mainserver.notification.infrastructure.in;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

class NotificationRoutingGuideControllerConditionTest {
    private final ApplicationContextRunner contextRunner =
            new ApplicationContextRunner().withUserConfiguration(TestConfiguration.class);

    @Test
    @DisplayName("app.environment가 prod이면 알림 이동 가이드 컨트롤러를 등록하지 않는다")
    void appEnvironmentProd_doesNotRegisterRoutingGuideController() {
        contextRunner.withPropertyValues("app.environment=prod").run(context -> {
            assertThat(context).doesNotHaveBean(NotificationRoutingGuideController.class);
        });
    }

    @Test
    @DisplayName("app.environment가 prod가 아니면 알림 이동 가이드 컨트롤러를 등록한다")
    void appEnvironmentNonProd_registersRoutingGuideController() {
        contextRunner.withPropertyValues("app.environment=dev").run(context -> {
            assertThat(context).hasSingleBean(NotificationRoutingGuideController.class);
        });
    }

    @Configuration(proxyBeanMethods = false)
    @Import(NotificationRoutingGuideController.class)
    private static class TestConfiguration {}
}
