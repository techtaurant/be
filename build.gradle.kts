import org.flywaydb.core.Flyway
import org.flywaydb.core.api.FlywayException
import org.jooq.codegen.gradle.CodegenTask
import org.jooq.meta.jaxb.ForcedType
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.images.builder.ImageFromDockerfile
import org.testcontainers.utility.DockerImageName
import java.util.zip.ZipFile

buildscript {
    repositories {
        mavenCentral()
    }

    dependencies {
        // jooqCodegen이 앱과 같은 버전의 Flyway와 드라이버로 마이그레이션을 적용하게 한다.
        classpath(platform("org.springframework.boot:spring-boot-dependencies:${libs.versions.springBoot.get()}"))
        classpath("org.flywaydb:flyway-database-postgresql")
        classpath("org.postgresql:postgresql")
        classpath("org.testcontainers:postgresql:1.21.4")
    }
}

plugins {
    kotlin("jvm") version "1.9.25"
    kotlin("plugin.spring") version "1.9.25"
    id("org.springframework.boot") version libs.versions.springBoot
    id("io.spring.dependency-management") version "1.1.7"
    id("org.jooq.jooq-codegen-gradle") version "3.19.27"
    id("com.diffplug.spotless") version "6.25.0"
    jacoco
}

group = "com.techtaurant"
version = "0.0.1-SNAPSHOT"
description = "main-server"

extra["opentelemetry.version"] = "1.60.1"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17)
    }
}

repositories {
    mavenCentral()
}

val deployCheck =
    sourceSets.create("deployCheck") {
        compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
        runtimeClasspath += sourceSets.main.get().runtimeClasspath
    }

tasks.register<JavaExec>("linkMergePreview") {
    classpath = deployCheck.runtimeClasspath
    mainClass.set("com.techtaurant.mainserver.link.LinkMergePreviewKt")
}

dependencies {
    implementation(enforcedPlatform("io.opentelemetry.instrumentation:opentelemetry-instrumentation-bom:2.26.1"))
    implementation("org.springframework.data:spring-data-commons")
    implementation("org.springframework.boot:spring-boot-starter-jooq")
    implementation("org.jooq:jooq-kotlin")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-client")
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin")
    implementation("io.modelcontextprotocol.sdk:mcp-core:2.1.1")
    implementation("io.modelcontextprotocol.sdk:mcp-json-jackson2:2.1.1")
    implementation("com.google.guava:guava:33.6.0-jre")
    implementation("org.jetbrains.kotlin:kotlin-reflect")

    // Database
    implementation("org.postgresql:postgresql")
    jooqCodegen("org.postgresql:postgresql")
    implementation("com.github.gavlyukovskiy:p6spy-spring-boot-starter:1.9.0")

    // Environment Variables
    implementation("me.paulschwarz:spring-dotenv:4.0.0")

    // Testing
    testImplementation(deployCheck.output)
    testImplementation("io.mockk:mockk:1.13.10")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.jetbrains.kotlin:kotlin-test-junit5")
    testImplementation("org.springframework.security:spring-security-test")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

    // E2E Testing
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers:1.21.4")
    testImplementation("org.testcontainers:postgresql:1.21.4")
    testImplementation("org.testcontainers:testcontainers-bom:1.21.4")

    // REST Assured for API Testing
    testImplementation("io.rest-assured:rest-assured:5.4.0")

    // Test Database
    testRuntimeOnly("org.postgresql:postgresql")

    // Flyway
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")

    // Swagger
    implementation("org.springdoc:springdoc-openapi-starter-webmvc-ui:2.8.14")

    // JWT
    implementation("io.jsonwebtoken:jjwt-api:0.12.6")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:0.12.6")
    runtimeOnly("io.jsonwebtoken:jjwt-jackson:0.12.6")

    // UUID V7
    implementation("com.github.f4b6a3:uuid-creator:6.0.0")

    // ShedLock - DB 기반 스케줄러 중복 실행 방지
    implementation("net.javacrumbs.shedlock:shedlock-spring:7.10.1")
    implementation("net.javacrumbs.shedlock:shedlock-provider-jdbc-template:7.10.1")

    // Caffeine Cache
    implementation("com.github.ben-manes.caffeine:caffeine:3.1.8")

    // User Submitted Page Fetching
    implementation("org.apache.httpcomponents.client5:httpclient5")

    // HTML Fetching and Sanitization
    implementation("org.jsoup:jsoup:1.18.3")
    implementation("com.microsoft.playwright:playwright:1.61.0") {
        exclude(group = "org.slf4j", module = "slf4j-simple")
    }

    // Observability
    implementation("io.micrometer:micrometer-registry-prometheus")
    implementation("io.opentelemetry:opentelemetry-api")
    implementation("io.opentelemetry.instrumentation:opentelemetry-spring-boot-starter")

    // AWS SDK v2
    implementation(platform("software.amazon.awssdk:bom:2.29.52"))
    implementation("software.amazon.awssdk:s3")
}

kotlin {
    sourceSets.named("main") {
        kotlin.srcDir("src/main/generated")
    }

    compilerOptions {
        freeCompilerArgs.addAll("-Xjsr305=strict")
    }
}

val jooqCodegenTables =
    listOf(
        "agent_token_rooms",
        "agent_tokens",
        "attachments",
        "categories",
        "comment_like_log",
        "comments",
        "deleted_posts",
        "link_crawl_batches",
        "link_crawl_failed_jobs",
        "link_crawl_runs",
        "link_daily_stats",
        "link_like_log",
        "link_read_log",
        "link_tags",
        "link_view_log",
        "links",
        "message_like_log",
        "message_mentions",
        "message_reposts",
        "message_rooms",
        "messages",
        "notification_arguments",
        "notification_recipients",
        "notifications",
        "organization_follows",
        "organization_invites",
        "organization_join_requests",
        "organization_members",
        "organizations",
        "post_coauthors",
        "post_daily_stats",
        "post_draft_settings",
        "post_like_log",
        "post_read_log",
        "post_tags",
        "post_view_log",
        "posts",
        "review_draft_tags",
        "review_drafts",
        "room_members",
        "room_reply_notices",
        "series",
        "series_posts",
        "tags",
        "user_bans",
        "user_follows",
        "user_links",
        "user_refresh_tokens",
        "user_tokens",
        "users",
    )

// DB ENUM도 생성 대상에 포함해야 jOOQ가 네이티브 바인딩을 유지하면서 도메인 enum으로 변환한다.
val postgresEnumTypes =
    mapOf(
        "attachment_reference_type" to "attachment.enums.AttachmentReferenceType",
        "attachment_status" to "attachment.enums.AttachmentStatus",
        "link_preview_status" to "link.enums.LinkPreviewStatus",
        "message_kind" to "message.enums.MessageKind",
        "notification_target_type" to "notification.enums.NotificationTargetType",
        "notification_type" to "notification.enums.NotificationType",
        "organization_invite_status" to "organization.enums.OrganizationInviteStatus",
        "organization_join_request_status" to "organization.enums.OrganizationJoinRequestStatus",
        "organization_role" to "organization.enums.OrganizationRole",
        "review_draft_status" to "agent.enums.ReviewDraftStatus",
        "user_role" to "user.enums.UserRole",
        "user_provider" to "security.enums.OAuthProvider",
        "post_status" to "post.enums.PostStatusEnum",
        "link_crawl_run_trigger_type" to "link.enums.LinkCrawlRunTriggerType",
        "link_crawl_run_status" to "link.enums.LinkCrawlRunStatus",
    )

jooq {
    configuration {
        generator {
            name = "org.jooq.codegen.KotlinGenerator"
            database {
                name = "org.jooq.meta.postgres.PostgresDatabase"
                inputSchema = "public"
                includes = (jooqCodegenTables + postgresEnumTypes.keys).joinToString("|")
                forcedTypes =
                    postgresEnumTypes.map { (type, domainEnum) ->
                        ForcedType()
                            .withIncludeTypes(type)
                            .withUserType("com.techtaurant.mainserver.$domainEnum")
                            .withEnumConverter(true)
                    }
            }
            generate {
                isImplicitJoinPathsToOne = false
                isImplicitJoinPathsToMany = false
            }
            target {
                packageName = "com.techtaurant.mainserver.jooq"
                directory = "src/main/generated"
            }
        }
    }
}

// 생성자가 실패하면 Gradle이 close()를 부르지 않으므로, 실패할 수 있는 일은 start()에서 한다.
abstract class CodegenPostgres : BuildService<BuildServiceParameters.None>, AutoCloseable {
    private var container: PostgreSQLContainer<*>? = null

    fun start(dockerfile: File): PostgreSQLContainer<*> {
        val image =
            ImageFromDockerfile("techtaurant/postgres-bigm-test:15-alpine", false)
                .withDockerfile(dockerfile.toPath())
                .withBuildArg("POSTGRES_VERSION", "15-alpine")
                .get()
        val postgres =
            PostgreSQLContainer(DockerImageName.parse(image).asCompatibleSubstituteFor("postgres"))
                .withCommand("postgres", "-c", "shared_preload_libraries=pg_bigm")
        container = postgres
        postgres.start()
        return postgres
    }

    override fun close() {
        container?.stop()
    }
}

val codegenPostgres = gradle.sharedServices.registerIfAbsent("codegenPostgres", CodegenPostgres::class)
val migrationPath = "src/main/resources/db/migration"

// 통합 브랜치로 보내는 작업은 -PmigrationBase=origin/<통합 브랜치>로 기준을 바꾼다.
val migrationBase = providers.gradleProperty("migrationBase").getOrElse("origin/dev")

fun extractBaseMigrations(): File {
    val directory = layout.buildDirectory.dir("tmp/jooqCodegen").get().asFile
    val archive = directory.resolve("base.zip")
    directory.mkdirs()
    val gitArchive =
        providers.exec {
            commandLine("git", "archive", "--format=zip", "--output=$archive", migrationBase, migrationPath)
            isIgnoreExitValue = true
        }
    if (gitArchive.result.get().exitValue != 0) {
        val gitError = gitArchive.standardError.asText.get()
        val fetchArguments = migrationBase.replaceFirst("/", " ")
        throw GradleException("${migrationBase}의 마이그레이션을 읽지 못했습니다. `git fetch $fetchArguments`를 먼저 실행하세요.\n$gitError")
    }
    // git archive는 zip의 주석에 커밋 해시를 남긴다.
    val baseCommit = ZipFile(archive).use { it.comment }
    logger.lifecycle("$migrationBase($baseCommit)의 마이그레이션을 먼저 적용합니다.")

    val baseDirectory = directory.resolve("base")
    sync {
        from(zipTree(archive))
        into(baseDirectory)
    }
    return baseDirectory.resolve(migrationPath)
}

fun createFlyway(
    postgres: PostgreSQLContainer<*>,
    migrationDirectory: File,
): Flyway =
    Flyway.configure(Flyway::class.java.classLoader)
        .dataSource(postgres.jdbcUrl, postgres.username, postgres.password)
        .locations("filesystem:$migrationDirectory")
        .validateMigrationNaming(true)
        // 기본값 *:future를 두면 기준 브랜치의 마지막 마이그레이션을 지워도 통과한다.
        .ignoreMigrationPatterns("*:pending")
        .configuration(mapOf("flyway.postgresql.transactional.lock" to "false"))
        .load()

fun validateAgainstBase(flyway: Flyway) {
    try {
        flyway.validate()
    } catch (exception: FlywayException) {
        throw GradleException(
            """
            |마이그레이션이 기준 브랜치 ${migrationBase}와 맞지 않습니다.
            |- 브랜치가 기준 브랜치보다 뒤처졌으면 최신 기준 브랜치를 합칩니다.
            |- 새 파일의 번호는 기준 브랜치의 가장 큰 번호 + 1로 바꿉니다.
            |- 기준 브랜치에 있는 파일은 고치거나 지우지 않습니다. 고칠 것은 새 마이그레이션으로 더합니다.
            |- 아래 메시지가 권하는 repair, outOfOrder, ignoreMigrationPatterns는 쓰지 않습니다.
            |
            |${exception.message}
            """.trimMargin(),
            exception,
        )
    }
}

// Gradle은 jooqCodegen을 실행하기 직전에 지난번에 생성한 파일을 지운다. 실패해도 그 파일이 남도록 검사를 먼저 끝낸다.
val migrateCodegenPostgres by tasks.registering {
    usesService(codegenPostgres)
    doLast {
        val baseMigrationDirectory = extractBaseMigrations()
        val postgres = codegenPostgres.get().start(file("docker/postgres/Dockerfile"))
        createFlyway(postgres, baseMigrationDirectory).migrate()

        val flyway = createFlyway(postgres, file(migrationPath))
        validateAgainstBase(flyway)
        flyway.migrate()

        jooq.configuration {
            jdbc {
                driver = "org.postgresql.Driver"
                url = postgres.jdbcUrl
                user = postgres.username
                password = postgres.password
            }
        }
    }
}

tasks.named<CodegenTask>("jooqCodegen") {
    dependsOn(migrateCodegenPostgres)
    usesService(codegenPostgres)
    // 마이그레이션은 이 작업의 입력으로 선언되어 있지 않으므로 늘 다시 생성한다.
    outputs.upToDateWhen { false }
}

// JaCoCo Configuration
jacoco {
    toolVersion = "0.8.11"
}

// Configure test task
tasks.withType<Test> {
    useJUnitPlatform()
    finalizedBy("jacocoTestReport")
}

// Configure bootRun task for development
tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    environment("SPRING_PROFILES_ACTIVE", "dev")
}

// Configure JaCoCo Test Report Task
tasks.named<JacocoReport>("jacocoTestReport") {
    dependsOn(tasks.withType<Test>())

    reports {
        xml.required.set(true)
        html.required.set(true)
        csv.required.set(false)
    }

    classDirectories.setFrom(
        files(
            classDirectories.files.map { file ->
                fileTree(file) {
                    exclude(
                        "**/config/**",
                        "**/entity/**",
                        "**/dto/**",
                        "**/jooq/**",
                        "**/Application.class",
                        "**/ApplicationKt.class",
                    )
                }
            },
        ),
    )

    finalizedBy("jacocoTestCoverageVerification")
}

// Configure JaCoCo Coverage Verification Task
tasks.named<JacocoCoverageVerification>("jacocoTestCoverageVerification") {
    dependsOn("jacocoTestReport")

    // 리포트와 같은 대상을 측정해야 두 태스크의 커버리지 수치가 갈라지지 않는다.
    // 검증에만 src/main/generated의 jOOQ 생성 코드가 포함되어 기준을 왜곡하고 있었다.
    classDirectories.setFrom(tasks.named<JacocoReport>("jacocoTestReport").map { it.classDirectories })

    violationRules {
        rule {
            element = "BUNDLE"

            limit {
                counter = "METHOD"
                value = "COVEREDRATIO"
                minimum = "0.70".toBigDecimal()
            }

            limit {
                counter = "BRANCH"
                value = "COVEREDRATIO"
                minimum = "0.60".toBigDecimal()
            }

            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = "0.70".toBigDecimal()
            }
        }
    }
}

// Spotless Configuration
spotless {
    kotlin {
        target("src/**/*.kt")
        targetExclude("src/main/generated/**/*.kt")
        ktlint("1.2.1")
        trimTrailingWhitespace()
        endWithNewline()
    }
    kotlinGradle {
        target("*.gradle.kts")
        ktlint("1.2.1")
    }
}
