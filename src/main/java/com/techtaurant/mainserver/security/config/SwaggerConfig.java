package com.techtaurant.mainserver.security.config;

import com.techtaurant.mainserver.common.dto.Unit;
import com.techtaurant.mainserver.security.SecurityConstants;
import com.techtaurant.mainserver.security.jwt.JwtConstants;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger OpenAPI 설정
 *
 * Cookie 기반 인증을 사용하여 /api/ 엔드포인트 테스트 가능
 * OAuth 로그인 후 브라우저에 설정된 accessToken cookie를 통해 인증됨
 * baseUrl은 환경 변수 SWAGGER_BASE_URL에서 로드되며, 기본값은 http://localhost:8080
 */
@Configuration
@ConditionalOnProperty(
        name = {"springdoc.api-docs.enabled"},
        havingValue = "true",
        matchIfMissing = true)
public class SwaggerConfig {
    private static final String COOKIE_AUTH_SCHEME = "cookieAuth";

    // springdoc은 kotlin.Unit을 스키마에서 빼 주었지만(SpringDocKotlinConfiguration) Java로 옮긴 Unit은 알지 못한다.
    // 같은 처리를 직접 등록해 ApiResponse<Unit>의 스키마(ApiResponseUnit)에 data 속성이 생기지 않게 한다.
    static {
        SpringDocUtils.getConfig().addJavaTypeToIgnore(Unit.class);
    }

    private final String swaggerBaseUrl;

    public SwaggerConfig(@Value("${swagger.base-url}") String swaggerBaseUrl) {
        this.swaggerBaseUrl = swaggerBaseUrl;
    }

    @Bean
    public OpenAPI openAPI() {
        return new OpenAPI()
                .info(apiInfo())
                .servers(List.of(new Server().url(swaggerBaseUrl).description("API Server")))
                .components(securityComponents())
                .addSecurityItem(new SecurityRequirement().addList(COOKIE_AUTH_SCHEME));
    }

    @Bean
    public OpenApiCustomizer openApiCustomizer() {
        return openApi -> openApi.getPaths().forEach((path, pathItem) -> {
            if (path.startsWith(SecurityConstants.OPEN_API_PREFIX)) {
                for (Operation operation : pathItem.readOperations()) {
                    operation.setSecurity(List.of());
                }
            }
        });
    }

    private Info apiInfo() {
        return new Info()
                .title("Techtaurant API")
                .description(buildDescription())
                .version("1.0.0");
    }

    private String buildDescription() {
        return "Techtaurant Main Server API Documentation\n\n"
                + "## 인증 방법\n"
                + "`/api/` 엔드포인트는 로그인이 필요합니다.\n\n"
                + "1. [Google OAuth 로그인](/oauth2/authorization/google)으로 로그인\n"
                + "2. 로그인 성공 시 브라우저에 `accessToken` cookie가 설정됨\n"
                + "3. Swagger UI에서 `/api/` 엔드포인트 테스트 가능\n\n"
                + "> Note: 브라우저에서 Swagger UI를 사용할 때 cookie가 자동으로 전송됩니다.";
    }

    /**
     * Cookie 기반 인증 Security Scheme 설정
     * accessToken cookie를 사용하여 API 인증
     */
    private Components securityComponents() {
        return new Components()
                .addSecuritySchemes(
                        COOKIE_AUTH_SCHEME,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.APIKEY)
                                .in(SecurityScheme.In.COOKIE)
                                .name(JwtConstants.ACCESS_TOKEN_COOKIE)
                                .description("OAuth 로그인 후 자동으로 설정되는 accessToken cookie"));
    }
}
