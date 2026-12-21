package com.techtaurant.mainserver.notification.infrastructure.in;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;

import com.techtaurant.mainserver.base.IntegrationTest;
import com.techtaurant.mainserver.notification.enums.NotificationType;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

@DisplayName("NotificationRoutingGuideController 통합 테스트")
class NotificationRoutingGuideControllerIntegrationTest extends IntegrationTest {
    @Test
    @DisplayName("인증 없이 요청하면 모든 알림 타입의 이동 가이드를 HTML로 반환한다")
    void getRoutingGuide_returnsHtmlCoveringEveryNotificationType() {
        String guideHtml = given().when()
                .get("/open-api/docs/notifications")
                .then()
                .statusCode(HttpStatus.OK.value())
                .contentType(startsWith(MediaType.TEXT_HTML_VALUE))
                .extract()
                .asString();

        List<String> notificationTypeNames =
                Arrays.stream(NotificationType.values()).map(Enum::name).toList();
        assertThat(guideHtml).contains(notificationTypeNames);
    }
}
