package com.techtaurant.mainserver.base

import com.techtaurant.mainserver.jooq.Public
import org.assertj.core.api.Assertions.assertThat
import org.jooq.EnumType
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.core.io.support.PathMatchingResourcePatternResolver
import org.springframework.jdbc.core.JdbcTemplate
import java.util.UUID

@DisplayName("Flyway 마이그레이션 검증 테스트")
class FlywayMigrationValidationTest : IntegrationTest() {
    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Test
    @DisplayName("전체 마이그레이션은 fresh PostgreSQL에 적용되고 링크 통계 마이그레이션 버전이 충돌하지 않는다")
    fun flywayMigrationsApplySuccessfullyWithoutLinkStatsVersionConflicts() {
        val failedMigrationCount =
            jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = false",
                Long::class.java,
            ) ?: 0L
        val appliedVersions =
            jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank",
                String::class.java,
            )

        assertThat(failedMigrationCount).isZero()
        assertThat(appliedVersions).doesNotHaveDuplicates()
        assertThat(appliedVersions).contains("32", "33", "35", "36", "37")
    }

    @Test
    @DisplayName("게시물 검색 마이그레이션은 tsvector 자산을 제거하고 유효한 pg_bigm 인덱스를 생성한다")
    fun postBigmSearchIndexMigrationsCreateValidIndexes() {
        val appliedVersions =
            jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE version IN ('45', '46')",
                String::class.java,
            )
        val validIndexNames =
            jdbcTemplate.queryForList(
                """
                SELECT indexrelid::regclass::text
                FROM pg_index
                WHERE indexrelid IN (
                    to_regclass('idx_posts_title_lower_bigm'),
                    to_regclass('idx_posts_content_lower_bigm')
                )
                  AND indisvalid
                """.trimIndent(),
                String::class.java,
            )
        val tsvectorColumnCount =
            jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.columns WHERE table_name = 'posts' AND column_name = 'content_tsvector'",
                Int::class.java,
            )

        assertThat(appliedVersions).containsExactlyInAnyOrder("45", "46")
        assertThat(tsvectorColumnCount).isZero()
        assertThat(validIndexNames)
            .containsExactlyInAnyOrder(
                "idx_posts_title_lower_bigm",
                "idx_posts_content_lower_bigm",
            )
    }

    @Test
    @DisplayName("부제 검색 색인은 발행한 글의 소문자 부제만 담는 유효한 pg_bigm 색인이다")
    fun postSubtitleSearchIndex_afterMigration_isValidForPublishedPostsOnly() {
        // Given
        val indexName = "idx_posts_subtitle_lower_bigm"

        // When
        val definitions =
            jdbcTemplate.queryForList(
                "SELECT pg_get_indexdef(indexrelid) FROM pg_index WHERE indexrelid = to_regclass(?) AND indisvalid",
                String::class.java,
                indexName,
            )

        // Then
        assertThat(definitions).containsExactly(
            "CREATE INDEX $indexName ON public.posts USING gin (lower((subtitle)::text) gin_bigm_ops) " +
                "WHERE (status = 'PUBLISHED'::post_status)",
        )
    }

    @Test
    @DisplayName("부제 검색 색인은 IF NOT EXISTS 없이 CREATE INDEX CONCURRENTLY 한 문장으로 만든다")
    fun postSubtitleSearchIndex_migration_createsConcurrentlyInSingleStatement() {
        // Given
        val indexName = "idx_posts_subtitle_lower_bigm"
        val migrations = PathMatchingResourcePatternResolver().getResources("classpath*:db/migration/V*__*.sql")

        // When
        val statements =
            migrations.map { it.getContentAsString(Charsets.UTF_8) }
                .filter { indexName in it }
                .flatMap { it.replace(Regex("--[^\\n]*"), "").split(';') }
                .map { it.trim().replace(Regex("\\s+"), " ") }
                .filter { it.isNotEmpty() }

        // Then
        assertThat(statements).singleElement().asString().startsWithIgnoringCase("CREATE INDEX CONCURRENTLY $indexName ")
    }

    @Test
    @DisplayName("메시지 검색 색인은 지우지 않은 메시지와 답글의 검색어를 소문자로 담는 유효한 pg_bigm 색인이다")
    fun messageSearchIndex_afterMigration_isValidForUndeletedMessagesOnly() {
        // Given
        val indexName = "idx_messages_search_text_lower_bigm"

        // When
        val definitions =
            jdbcTemplate.queryForList(
                "SELECT pg_get_indexdef(indexrelid) FROM pg_index WHERE indexrelid = to_regclass(?) AND indisvalid",
                String::class.java,
                indexName,
            )

        // Then
        assertThat(definitions).containsExactly(
            "CREATE INDEX $indexName ON public.messages USING gin (lower(search_text) gin_bigm_ops) WHERE (deleted_at_utc IS NULL)",
        )
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(
        "title, lower((title)::text)",
        "summary, lower(summary)",
        "canonical_url, lower(SUBSTRING(canonical_url FROM 9))",
    )
    @DisplayName("링크 검색 색인은 제목, 설명, https://를 뺀 주소를 소문자로 담는 유효한 pg_bigm 색인이다")
    fun linkSearchIndex_afterMigration_isValidForSearchExpression(
        column: String,
        expression: String,
    ) {
        // Given
        val indexName = "idx_links_${column}_lower_bigm"

        // When
        val definitions =
            jdbcTemplate.queryForList(
                "SELECT pg_get_indexdef(indexrelid) FROM pg_index WHERE indexrelid = to_regclass(?) AND indisvalid",
                String::class.java,
                indexName,
            )

        // Then
        assertThat(definitions).containsExactly("CREATE INDEX $indexName ON public.links USING gin ($expression gin_bigm_ops)")
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["name", "description"])
    @DisplayName("방 이름과 소개 검색 색인은 각 칸을 소문자로 바꿔 담는 유효한 pg_bigm 색인이다")
    fun roomSearchIndex_afterMigration_isValidForLowercaseColumn(column: String) {
        // Given
        val indexName = "idx_tags_${column}_lower_bigm"

        // When
        val definitions =
            jdbcTemplate.queryForList(
                "SELECT pg_get_indexdef(indexrelid) FROM pg_index WHERE indexrelid = to_regclass(?) AND indisvalid",
                String::class.java,
                indexName,
            )

        // Then
        assertThat(definitions).containsExactly("CREATE INDEX $indexName ON public.tags USING gin (lower(($column)::text) gin_bigm_ops)")
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = ["name", "description"])
    @DisplayName("방 이름과 소개 검색 색인은 각각 IF NOT EXISTS 없이 CREATE INDEX CONCURRENTLY 한 문장으로 만든다")
    fun roomSearchIndex_migration_createsConcurrentlyInSingleStatement(column: String) {
        // Given
        val indexName = "idx_tags_${column}_lower_bigm"
        val migrations = PathMatchingResourcePatternResolver().getResources("classpath*:db/migration/V*__*.sql")

        // When
        val statements =
            migrations.map { it.getContentAsString(Charsets.UTF_8) }
                .filter { indexName in it }
                .flatMap { it.replace(Regex("--[^\\n]*"), "").split(';') }
                .map { it.trim().replace(Regex("\\s+"), " ") }
                .filter { it.isNotEmpty() }

        // Then
        assertThat(statements).singleElement().asString().startsWithIgnoringCase("CREATE INDEX CONCURRENTLY $indexName ")
    }

    @Test
    @DisplayName("사용자 이름 검색 마이그레이션은 lower(name)에 유효한 pg_bigm 인덱스를 생성한다")
    fun userNameBigmSearchIndexMigrationCreatesValidIndex() {
        val validIndexDefinitions =
            jdbcTemplate.queryForList(
                """
                SELECT pg_get_indexdef(indexrelid)
                FROM pg_index
                WHERE indexrelid = to_regclass('idx_users_name_lower_bigm')
                  AND indisvalid
                """.trimIndent(),
                String::class.java,
            )

        assertThat(validIndexDefinitions)
            .singleElement()
            .asString()
            .endsWith("ON public.users USING gin (lower((name)::text) gin_bigm_ops)")
    }

    @Test
    @DisplayName("사용자 아이디와 소개 검색 마이그레이션은 두 칸에 유효한 pg_bigm 인덱스를 생성한다")
    fun userSearchIndexes_afterMigration_areValidForHandleAndBio() {
        // Given
        val handleIndex = "idx_users_handle_lower_bigm"
        val bioIndex = "idx_users_bio_lower_bigm"

        // When
        val validIndexDefinitions =
            jdbcTemplate.queryForList(
                """
                SELECT pg_get_indexdef(indexrelid)
                FROM pg_index
                WHERE indexrelid IN (to_regclass(?), to_regclass(?))
                  AND indisvalid
                """.trimIndent(),
                String::class.java,
                handleIndex,
                bioIndex,
            )

        // Then
        assertThat(validIndexDefinitions).containsExactlyInAnyOrder(
            "CREATE INDEX $handleIndex ON public.users USING gin (lower((handle)::text) gin_bigm_ops)",
            "CREATE INDEX $bioIndex ON public.users USING gin (lower((bio)::text) gin_bigm_ops)",
        )
    }

    @Test
    @DisplayName("절대 시각 호환 컬럼은 timestamp with time zone 타입으로 생성된다")
    fun absoluteInstantCompatibilityColumnsUseTimestamptz() {
        val expectedColumns =
            entityBaseTables.flatMap { tableName ->
                listOf(
                    TemporalColumn(tableName, "created_at_utc"),
                    TemporalColumn(tableName, "updated_at_utc"),
                )
            } + extraInstantColumns

        val columnTypes =
            jdbcTemplate.query(
                """
                SELECT table_name, column_name, data_type
                FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND column_name = ANY (?::text[])
                """.trimIndent(),
                { rs, _ ->
                    TemporalColumn(rs.getString("table_name"), rs.getString("column_name")) to rs.getString("data_type")
                },
                expectedColumns.map { it.columnName }.distinct().toTypedArray(),
            ).toMap()

        assertThat(columnTypes.keys).containsExactlyInAnyOrderElementsOf(expectedColumns)
        assertThat(columnTypes.values).allSatisfy { dataType ->
            assertThat(dataType).isEqualTo("timestamp with time zone")
        }
    }

    @Test
    @DisplayName("일별 통계 버킷 키는 timestamp가 아니라 date 타입으로 생성된다")
    fun dailyStatsBucketColumnsUseDate() {
        val columnTypes =
            jdbcTemplate.query(
                """
                SELECT table_name, data_type
                FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND table_name IN ('post_daily_stats', 'link_daily_stats')
                  AND column_name = 'stat_date'
                """.trimIndent(),
                { rs, _ -> rs.getString("table_name") to rs.getString("data_type") },
            ).toMap()

        assertThat(columnTypes)
            .containsExactlyInAnyOrderEntriesOf(
                mapOf(
                    "post_daily_stats" to "date",
                    "link_daily_stats" to "date",
                ),
            )
    }

    @Test
    @DisplayName("상태·유형 컬럼은 VARCHAR가 아니라 PostgreSQL 네이티브 ENUM 타입으로 생성되고 게시물 상태 기본값은 유지된다")
    fun statusAndTypeColumnsUseNativeEnumTypes() {
        val enumTypeNamesByColumn =
            jdbcTemplate.query(
                """
                SELECT table_name, column_name, udt_name
                FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND (table_name, column_name) IN (
                      ('users', 'role'),
                      ('users', 'provider'),
                      ('posts', 'status'),
                      ('link_crawl_runs', 'trigger_type'),
                      ('link_crawl_runs', 'status')
                  )
                """.trimIndent(),
                { rs, _ -> "${rs.getString("table_name")}.${rs.getString("column_name")}" to rs.getString("udt_name") },
            ).toMap()
        val postStatusDefault =
            jdbcTemplate.queryForObject(
                """
                SELECT column_default
                FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'posts' AND column_name = 'status'
                """.trimIndent(),
                String::class.java,
            )

        assertThat(enumTypeNamesByColumn)
            .containsExactlyInAnyOrderEntriesOf(
                mapOf(
                    "users.role" to "user_role",
                    "users.provider" to "user_provider",
                    "posts.status" to "post_status",
                    "link_crawl_runs.trigger_type" to "link_crawl_run_trigger_type",
                    "link_crawl_runs.status" to "link_crawl_run_status",
                ),
            )
        assertThat(postStatusDefault).isEqualTo("'PUBLISHED'::post_status")
    }

    @Test
    @DisplayName("PostgreSQL ENUM 컬럼의 값 집합은 jOOQ 리터럴 및 도메인 enum 이름과 일치한다")
    fun postgresEnumLabelsMatchGeneratedAndDomainEnums() {
        val labelsByColumn =
            jdbcTemplate.query(
                """
                SELECT c.table_name, c.column_name, e.enumlabel
                FROM information_schema.columns c
                JOIN pg_type t ON t.typname = c.udt_name AND t.typnamespace = c.udt_schema::regnamespace
                JOIN pg_enum e ON e.enumtypid = t.oid
                WHERE c.table_schema = 'public'
                """.trimIndent(),
                { rs, _ -> "${rs.getString("table_name")}.${rs.getString("column_name")}" to rs.getString("enumlabel") },
            ).groupBy({ it.first }, { it.second })
        val enumFields =
            Public.PUBLIC.tables.flatMap { table ->
                table.fields().filter { it.type.isEnum }.map { field -> "${table.name}.${field.name}" to field }
            }.toMap()

        assertThat(enumFields.keys).containsExactlyInAnyOrderElementsOf(labelsByColumn.keys)
        enumFields.forEach { (column, field) ->
            val labels = labelsByColumn.getValue(column)
            val generatedLabels = field.converter.fromType().enumConstants.map { (it as EnumType).literal }
            val domainNames = field.type.enumConstants.map { (it as Enum<*>).name }

            assertThat(generatedLabels).describedAs("jOOQ %s", column).containsExactlyInAnyOrderElementsOf(labels)
            assertThat(domainNames).describedAs("도메인 %s", column).containsExactlyInAnyOrderElementsOf(labels)
        }
    }

    @Test
    @DisplayName("절대 시각 sync trigger는 old TIMESTAMP와 new TIMESTAMPTZ 컬럼을 양방향 동기화한다")
    fun temporalSyncTriggersKeepOldAndUtcColumnsAligned() {
        val oldWriterTagId = UUID.randomUUID()
        val newWriterTagId = UUID.randomUUID()
        val linkId = UUID.randomUUID()

        jdbcTemplate.update(
            """
            INSERT INTO tags (id, name, created_at, updated_at)
            VALUES (?, ?, ?::timestamp, ?::timestamp)
            """.trimIndent(),
            oldWriterTagId,
            "old-writer-$oldWriterTagId",
            "2026-03-01 12:30:45",
            "2026-03-01 13:30:45",
        )

        jdbcTemplate.update(
            """
            INSERT INTO tags (id, name, created_at_utc, updated_at_utc)
            VALUES (?, ?, ?::timestamptz, ?::timestamptz)
            """.trimIndent(),
            newWriterTagId,
            "new-writer-$newWriterTagId",
            "2026-03-02 02:03:04Z",
            "2026-03-02 03:03:04Z",
        )

        jdbcTemplate.update(
            """
            INSERT INTO links (id, title, url, summary, published_at_utc)
            VALUES (?, ?, ?, ?, ?::timestamptz)
            """.trimIndent(),
            linkId,
            "UTC migration test link",
            "https://example.com/utc-migration-$linkId",
            "UTC migration summary",
            "2026-04-05 06:07:08Z",
        )

        jdbcTemplate.update(
            """
            UPDATE links
            SET published_at = ?::timestamp
            WHERE id = ?
            """.trimIndent(),
            "2026-04-06 07:08:09",
            linkId,
        )

        assertTemporalColumnsInSync("tags", oldWriterTagId, "created_at", "created_at_utc")
        assertTemporalColumnsInSync("tags", oldWriterTagId, "updated_at", "updated_at_utc")
        assertTemporalColumnsInSync("tags", newWriterTagId, "created_at", "created_at_utc")
        assertTemporalColumnsInSync("tags", newWriterTagId, "updated_at", "updated_at_utc")
        assertTemporalColumnsInSync("links", linkId, "published_at", "published_at_utc")
    }

    @Test
    @DisplayName("UTC 조회 경로 인덱스가 생성된다")
    fun utcTemporalReadPathIndexesExist() {
        val indexNames =
            jdbcTemplate.queryForList(
                "SELECT indexname FROM pg_indexes WHERE schemaname = 'public'",
                String::class.java,
            )

        assertThat(indexNames).contains(
            "idx_posts_cursor_utc",
            "idx_posts_updated_at_utc",
            "idx_comments_created_at_utc",
            "idx_post_view_log_post_created_utc",
            "idx_post_like_log_post_created_utc",
            "idx_notification_recipients_user_id_created_at_utc",
            "idx_links_created_at_utc_id",
            "idx_links_published_at_utc",
            "idx_link_view_log_link_created_utc",
            "idx_link_like_log_link_created_utc",
        )
    }

    @Test
    @DisplayName("홈 피드의 수 정렬 색인은 지우지 않은 맨 위 메시지를 수, 올린 시각, id의 내림차순으로 담는다")
    fun feedCountSortIndexesAreValidPartialIndexes() {
        val definitions =
            jdbcTemplate.queryForList(
                "SELECT pg_get_indexdef(indexrelid) FROM pg_index WHERE indisvalid AND indrelid = 'messages'::regclass",
                String::class.java,
            )

        assertThat(definitions).contains(
            *listOf("view_count", "like_count", "reply_count")
                .map {
                    "CREATE INDEX idx_messages_root_$it ON public.messages USING btree ($it DESC, created_at_utc DESC, id DESC) " +
                        "WHERE ((parent_message_id IS NULL) AND (deleted_at_utc IS NULL))"
                }.toTypedArray(),
        )
    }

    private fun assertTemporalColumnsInSync(
        tableName: String,
        id: UUID,
        oldColumnName: String,
        utcColumnName: String,
    ) {
        val inSync =
            jdbcTemplate.queryForObject(
                """
                SELECT ($oldColumnName IS NULL AND $utcColumnName IS NULL)
                    OR ($oldColumnName = $utcColumnName AT TIME ZONE 'UTC')
                FROM $tableName
                WHERE id = ?
                """.trimIndent(),
                Boolean::class.java,
                id,
            ) ?: false

        assertThat(inSync).isTrue()
    }

    private data class TemporalColumn(
        val tableName: String,
        val columnName: String,
    )

    companion object {
        private val entityBaseTables =
            listOf(
                "agent_tokens",
                "attachments",
                "categories",
                "comment_like_log",
                "comments",
                "link_crawl_batches",
                "link_crawl_failed_jobs",
                "link_crawl_runs",
                "link_daily_stats",
                "link_like_log",
                "link_read_log",
                "link_view_log",
                "links",
                "message_like_log",
                "messages",
                "notification_arguments",
                "notification_recipients",
                "notifications",
                "organization_follows",
                "organization_invites",
                "organization_join_requests",
                "organization_members",
                "organizations",
                "post_daily_stats",
                "post_like_log",
                "post_read_log",
                "post_view_log",
                "posts",
                "review_drafts",
                "room_members",
                "room_reply_notices",
                "series",
                "tags",
                "user_bans",
                "user_follows",
                "user_links",
                "user_refresh_tokens",
                "user_tokens",
                "users",
            )

        private val extraInstantColumns =
            listOf(
                TemporalColumn("agent_tokens", "expires_at_utc"),
                TemporalColumn("agent_tokens", "last_used_at_utc"),
                TemporalColumn("agent_tokens", "revoked_at_utc"),
                TemporalColumn("comments", "deleted_at_utc"),
                TemporalColumn("deleted_posts", "deleted_at_utc"),
                TemporalColumn("link_crawl_batches", "last_triggered_at_utc"),
                TemporalColumn("link_crawl_failed_jobs", "last_failed_at_utc"),
                TemporalColumn("link_crawl_failed_jobs", "resolved_at_utc"),
                TemporalColumn("link_crawl_runs", "started_at_utc"),
                TemporalColumn("link_crawl_runs", "finished_at_utc"),
                TemporalColumn("links", "published_at_utc"),
                TemporalColumn("message_mentions", "created_at_utc"),
                TemporalColumn("message_reposts", "created_at_utc"),
                TemporalColumn("message_rooms", "created_at_utc"),
                TemporalColumn("messages", "deleted_at_utc"),
                TemporalColumn("notification_recipients", "read_at_utc"),
                TemporalColumn("organization_invites", "expires_at_utc"),
                TemporalColumn("organization_join_requests", "resolved_at_utc"),
                TemporalColumn("post_coauthors", "created_at_utc"),
                TemporalColumn("posts", "stats_updated_at_utc"),
                TemporalColumn("review_drafts", "resolved_at_utc"),
                TemporalColumn("room_members", "joined_at_utc"),
                TemporalColumn("room_members", "last_read_at_utc"),
                TemporalColumn("user_refresh_tokens", "expires_at"),
            )
    }
}
