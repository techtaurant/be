package com.techtaurant.mainserver.base;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

@DisplayName("Flyway 마이그레이션 검증 테스트")
class FlywayMigrationValidationTest extends IntegrationTest {
    private static final List<String> entityBaseTables = List.of(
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
            "notification_arguments",
            "notification_recipients",
            "notifications",
            "post_daily_stats",
            "post_like_log",
            "post_read_log",
            "post_view_log",
            "posts",
            "tags",
            "user_bans",
            "user_follows",
            "user_links",
            "user_refresh_tokens",
            "user_tokens",
            "users");

    private static final List<TemporalColumn> extraInstantColumns = List.of(
            new TemporalColumn("comments", "deleted_at_utc"),
            new TemporalColumn("link_crawl_batches", "last_triggered_at_utc"),
            new TemporalColumn("link_crawl_failed_jobs", "last_failed_at_utc"),
            new TemporalColumn("link_crawl_failed_jobs", "resolved_at_utc"),
            new TemporalColumn("link_crawl_runs", "started_at_utc"),
            new TemporalColumn("link_crawl_runs", "finished_at_utc"),
            new TemporalColumn("links", "published_at_utc"),
            new TemporalColumn("notification_recipients", "read_at_utc"),
            new TemporalColumn("posts", "stats_updated_at_utc"),
            new TemporalColumn("user_refresh_tokens", "expires_at"));

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("전체 마이그레이션은 fresh PostgreSQL에 적용되고 링크 통계 마이그레이션 버전이 충돌하지 않는다")
    void flywayMigrationsApplySuccessfullyWithoutLinkStatsVersionConflicts() {
        Long queriedFailedMigrationCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = false", Long.class);
        long failedMigrationCount = queriedFailedMigrationCount != null ? queriedFailedMigrationCount : 0L;
        List<String> appliedVersions = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank",
                String.class);

        assertThat(failedMigrationCount).isZero();
        assertThat(appliedVersions).doesNotHaveDuplicates();
        assertThat(appliedVersions).contains("32", "33", "35", "36", "37");
    }

    @Test
    @DisplayName("게시물 검색 마이그레이션은 tsvector 자산을 제거하고 유효한 pg_bigm 인덱스를 생성한다")
    void postBigmSearchIndexMigrationsCreateValidIndexes() {
        List<String> appliedVersions = jdbcTemplate.queryForList(
                "SELECT version FROM flyway_schema_history WHERE version IN ('45', '46')", String.class);
        List<String> validIndexNames = jdbcTemplate.queryForList(
                """
                SELECT indexrelid::regclass::text
                FROM pg_index
                WHERE indexrelid IN (
                    to_regclass('idx_posts_title_lower_bigm'),
                    to_regclass('idx_posts_content_lower_bigm')
                )
                  AND indisvalid""",
                String.class);
        Integer tsvectorColumnCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.columns WHERE table_name = 'posts' AND column_name = 'content_tsvector'",
                Integer.class);

        assertThat(appliedVersions).containsExactlyInAnyOrder("45", "46");
        assertThat(tsvectorColumnCount).isZero();
        assertThat(validIndexNames)
                .containsExactlyInAnyOrder("idx_posts_title_lower_bigm", "idx_posts_content_lower_bigm");
    }

    @Test
    @DisplayName("절대 시각 호환 컬럼은 timestamp with time zone 타입으로 생성된다")
    void absoluteInstantCompatibilityColumnsUseTimestamptz() {
        List<TemporalColumn> expectedColumns = new ArrayList<>();
        for (String tableName : entityBaseTables) {
            expectedColumns.add(new TemporalColumn(tableName, "created_at_utc"));
            expectedColumns.add(new TemporalColumn(tableName, "updated_at_utc"));
        }
        expectedColumns.addAll(extraInstantColumns);

        // 배열을 그대로 넘기면 Java 가변 인자가 원소마다 바인딩 파라미터로 풀어 버린다. Kotlin처럼 text[] 파라미터 하나로 넘기려고 Object로 감싼다.
        String[] expectedColumnNames = expectedColumns.stream()
                .map(TemporalColumn::columnName)
                .distinct()
                .toArray(String[]::new);
        List<Map.Entry<TemporalColumn, String>> columnTypeRows = jdbcTemplate.query(
                """
                SELECT table_name, column_name, data_type
                FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND column_name = ANY (?::text[])""",
                (rs, rowNum) -> new SimpleEntry<>(
                        new TemporalColumn(rs.getString("table_name"), rs.getString("column_name")),
                        rs.getString("data_type")),
                (Object) expectedColumnNames);
        Map<TemporalColumn, String> columnTypes = new LinkedHashMap<>();
        for (Map.Entry<TemporalColumn, String> columnTypeRow : columnTypeRows) {
            columnTypes.put(columnTypeRow.getKey(), columnTypeRow.getValue());
        }

        assertThat(columnTypes.keySet()).containsExactlyInAnyOrderElementsOf(expectedColumns);
        assertThat(columnTypes.values())
                .allSatisfy(dataType -> assertThat(dataType).isEqualTo("timestamp with time zone"));
    }

    @Test
    @DisplayName("일별 통계 버킷 키는 timestamp가 아니라 date 타입으로 생성된다")
    void dailyStatsBucketColumnsUseDate() {
        List<Map.Entry<String, String>> columnTypeRows = jdbcTemplate.query(
                """
                SELECT table_name, data_type
                FROM information_schema.columns
                WHERE table_schema = 'public'
                  AND table_name IN ('post_daily_stats', 'link_daily_stats')
                  AND column_name = 'stat_date'""",
                (rs, rowNum) -> new SimpleEntry<>(rs.getString("table_name"), rs.getString("data_type")));
        Map<String, String> columnTypes = new LinkedHashMap<>();
        for (Map.Entry<String, String> columnTypeRow : columnTypeRows) {
            columnTypes.put(columnTypeRow.getKey(), columnTypeRow.getValue());
        }

        Map<String, String> expectedColumnTypes = new LinkedHashMap<>();
        expectedColumnTypes.put("post_daily_stats", "date");
        expectedColumnTypes.put("link_daily_stats", "date");
        assertThat(columnTypes).containsExactlyInAnyOrderEntriesOf(expectedColumnTypes);
    }

    @Test
    @DisplayName("상태·유형 컬럼은 VARCHAR가 아니라 PostgreSQL 네이티브 ENUM 타입으로 생성되고 게시물 상태 기본값은 유지된다")
    void statusAndTypeColumnsUseNativeEnumTypes() {
        List<Map.Entry<String, String>> enumTypeNameRows = jdbcTemplate.query(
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
                  )""",
                (rs, rowNum) -> new SimpleEntry<>(
                        rs.getString("table_name") + "." + rs.getString("column_name"), rs.getString("udt_name")));
        Map<String, String> enumTypeNamesByColumn = new LinkedHashMap<>();
        for (Map.Entry<String, String> enumTypeNameRow : enumTypeNameRows) {
            enumTypeNamesByColumn.put(enumTypeNameRow.getKey(), enumTypeNameRow.getValue());
        }
        String postStatusDefault = jdbcTemplate.queryForObject(
                """
                SELECT column_default
                FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'posts' AND column_name = 'status'""",
                String.class);

        Map<String, String> expectedEnumTypeNamesByColumn = new LinkedHashMap<>();
        expectedEnumTypeNamesByColumn.put("users.role", "user_role");
        expectedEnumTypeNamesByColumn.put("users.provider", "user_provider");
        expectedEnumTypeNamesByColumn.put("posts.status", "post_status");
        expectedEnumTypeNamesByColumn.put("link_crawl_runs.trigger_type", "link_crawl_run_trigger_type");
        expectedEnumTypeNamesByColumn.put("link_crawl_runs.status", "link_crawl_run_status");
        assertThat(enumTypeNamesByColumn).containsExactlyInAnyOrderEntriesOf(expectedEnumTypeNamesByColumn);
        assertThat(postStatusDefault).isEqualTo("'PUBLISHED'::post_status");
    }

    @Test
    @DisplayName("절대 시각 sync trigger는 old TIMESTAMP와 new TIMESTAMPTZ 컬럼을 양방향 동기화한다")
    void temporalSyncTriggersKeepOldAndUtcColumnsAligned() {
        UUID oldWriterTagId = UUID.randomUUID();
        UUID newWriterTagId = UUID.randomUUID();
        UUID linkId = UUID.randomUUID();

        jdbcTemplate.update(
                """
                INSERT INTO tags (id, name, created_at, updated_at)
                VALUES (?, ?, ?::timestamp, ?::timestamp)""",
                oldWriterTagId,
                "old-writer-" + oldWriterTagId,
                "2026-03-01 12:30:45",
                "2026-03-01 13:30:45");

        jdbcTemplate.update(
                """
                INSERT INTO tags (id, name, created_at_utc, updated_at_utc)
                VALUES (?, ?, ?::timestamptz, ?::timestamptz)""",
                newWriterTagId,
                "new-writer-" + newWriterTagId,
                "2026-03-02 02:03:04Z",
                "2026-03-02 03:03:04Z");

        jdbcTemplate.update(
                """
                INSERT INTO links (id, title, url, summary, published_at_utc)
                VALUES (?, ?, ?, ?, ?::timestamptz)""",
                linkId,
                "UTC migration test link",
                "https://example.com/utc-migration-" + linkId,
                "UTC migration summary",
                "2026-04-05 06:07:08Z");

        jdbcTemplate.update(
                """
                UPDATE links
                SET published_at = ?::timestamp
                WHERE id = ?""",
                "2026-04-06 07:08:09",
                linkId);

        assertTemporalColumnsInSync("tags", oldWriterTagId, "created_at", "created_at_utc");
        assertTemporalColumnsInSync("tags", oldWriterTagId, "updated_at", "updated_at_utc");
        assertTemporalColumnsInSync("tags", newWriterTagId, "created_at", "created_at_utc");
        assertTemporalColumnsInSync("tags", newWriterTagId, "updated_at", "updated_at_utc");
        assertTemporalColumnsInSync("links", linkId, "published_at", "published_at_utc");
    }

    @Test
    @DisplayName("UTC 조회 경로 인덱스가 생성된다")
    void utcTemporalReadPathIndexesExist() {
        List<String> indexNames =
                jdbcTemplate.queryForList("SELECT indexname FROM pg_indexes WHERE schemaname = 'public'", String.class);

        assertThat(indexNames)
                .contains(
                        "idx_posts_cursor_utc",
                        "idx_posts_updated_at_utc",
                        "idx_comments_created_at_utc",
                        "idx_post_view_log_post_created_utc",
                        "idx_post_like_log_post_created_utc",
                        "idx_notification_recipients_user_id_created_at_utc",
                        "idx_links_created_at_utc_id",
                        "idx_links_published_at_utc",
                        "idx_link_view_log_link_created_utc",
                        "idx_link_like_log_link_created_utc");
    }

    private void assertTemporalColumnsInSync(String tableName, UUID id, String oldColumnName, String utcColumnName) {
        Boolean queriedInSync = jdbcTemplate.queryForObject(
                "SELECT (" + oldColumnName + " IS NULL AND " + utcColumnName + " IS NULL)\n"
                        + "    OR (" + oldColumnName + " = " + utcColumnName + " AT TIME ZONE 'UTC')\n"
                        + "FROM " + tableName + "\n"
                        + "WHERE id = ?",
                Boolean.class,
                id);
        boolean inSync = queriedInSync != null ? queriedInSync : false;

        assertThat(inSync).isTrue();
    }

    private record TemporalColumn(String tableName, String columnName) {}
}
