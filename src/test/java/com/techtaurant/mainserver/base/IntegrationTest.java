package com.techtaurant.mainserver.base;

import com.techtaurant.mainserver.sitemap.application.SitemapScheduler;
import io.restassured.RestAssured;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
public abstract class IntegrationTest {
    /**
     * 게시물 검색 인덱스가 pg_bigm 확장을 요구하므로 공식 이미지 대신 확장을 빌드해 넣은 이미지를 쓴다.
     * docker-compose와 같은 Dockerfile을 쓰되 기존 테스트 PostgreSQL 버전은 유지한다.
     */
    private static final String postgresImageName = new ImageFromDockerfile(
                    "techtaurant/postgres-bigm-test:15-alpine", false)
            .withDockerfile(Path.of("docker/postgres/Dockerfile"))
            .withBuildArg("POSTGRES_VERSION", "15-alpine")
            .get();

    private static final PostgreSQLContainer<?> postgresContainer = new PostgreSQLContainer<>(
                    DockerImageName.parse(postgresImageName).asCompatibleSubstituteFor("postgres"))
            .withDatabaseName("techtaurant_test")
            .withUsername("test_user")
            .withPassword("test_password")
            .withExposedPorts(5432)
            // shared_preload_libraries는 서버 시작 시점에만 읽힌다.
            // PostgreSQLContainer 기본 명령의 fsync=off를 덮어쓰게 되므로 함께 넘긴다.
            // 빠지면 테스트마다 수행하는 전체 테이블 TRUNCATE가 디스크로 fsync하며 스위트가 수십 배 느려진다.
            .withCommand("postgres", "-c", "fsync=off", "-c", "shared_preload_libraries=pg_bigm")
            .waitingFor(Wait.forListeningPort().withStartupTimeout(Duration.ofSeconds(120)));

    static {
        postgresContainer.start();
    }

    // 자동 테스트 실행 시 예약 작업이 실제 S3에 접근하지 않도록 대체한다.
    @MockitoBean
    private SitemapScheduler sitemapScheduler;

    @LocalServerPort
    protected int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    public final void setUp() {
        cleanDatabase();
        RestAssured.port = port;
        RestAssured.basePath = "";
        RestAssured.baseURI = "http://localhost";
    }

    protected String getBaseUrl() {
        return "http://localhost:" + port;
    }

    protected void configureRestAssured() {
        RestAssured.enableLoggingOfRequestAndResponseIfValidationFails();
    }

    private void cleanDatabase() {
        List<String> tableNames = jdbcTemplate.queryForList(
                """
                SELECT tablename
                FROM pg_tables
                WHERE schemaname = 'public'
                  AND tablename <> 'flyway_schema_history'""",
                String.class);

        if (tableNames.isEmpty()) {
            return;
        }

        String truncateQuery = "TRUNCATE TABLE " + String.join(", ", tableNames) + " RESTART IDENTITY CASCADE";
        jdbcTemplate.execute(truncateQuery);
    }

    @DynamicPropertySource
    public static void dynamicProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> postgresContainer.getJdbcUrl());
        registry.add("spring.datasource.username", () -> postgresContainer.getUsername());
        registry.add("spring.datasource.password", () -> postgresContainer.getPassword());
    }
}
