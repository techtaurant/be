## Not Todo

- Swagger 성공 응답 스키마를 맞추기 위해 `*ApiResponse` 같은 Swagger 전용 wrapper DTO를 새로 만들지 않는다.
- 성공 응답은 Controller/Docs 메서드의 실제 반환 타입(`ApiResponse<SomeResponse>`)에서 SpringDoc이 자동 추론하도록 둔다.
- Swagger 테스트의 media type 경로를 맞추기 위해 Controller mapping에 불필요한 `produces`를 추가하지 않는다.
- 서버 내부 시간은 항상 UTC 기준으로 동작시킨다. 별도 `Clock` Bean 또는 `TimeConfig`를 만들지 말고, JVM/JPA/Jackson 기본 시간대를 UTC로 고정한 상태에서 `Instant`, `ZoneOffset.UTC`를 명시적으로 사용한다.

## Temporal Rules

- 절대 시각(생성/수정/만료/로그 시각 등)은 PostgreSQL `TIMESTAMPTZ`, Kotlin/Java `Instant`로 관리한다.
- 날짜 단위 집계/버킷(일별 통계 키 등)은 PostgreSQL `DATE`, Kotlin/Java `LocalDate`로 관리하고 기준 날짜는 `ZoneOffset.UTC`에서 계산한다.
- `LocalDateTime`, `java.util.Date`, `java.sql.Timestamp`는 도메인/엔티티/DTO의 시간 타입으로 새로 사용하지 않는다. 외부 라이브러리 경계에서 필요할 때만 변환한다.
- 기존 `TIMESTAMP` 컬럼을 UTC 컬럼으로 전환할 때는 expand-contract 방식으로 `*_utc TIMESTAMPTZ` 컬럼을 추가하고, backfill과 old/new 컬럼 동기화 trigger를 둔 뒤 애플리케이션 read/write 경로를 UTC 컬럼으로 옮긴다.

## Migration Rules

- 마이그레이션 번호는 `dev`의 가장 큰 번호 + 1이다. 스택이면 아래 브랜치의 가장 큰 번호 + 1이다. 합치기 직전에 최신 `dev` 위로 옮기고 다시 확인한다. 겹치면 나중에 합치는 PR이 바꾼다. `out-of-order`는 켜지 않는다.
- SQL 주석과 테스트에 다른 마이그레이션의 번호를 적지 않는다. 번호를 바꿀 때 파일 이름만 바꾸면 되게 한다.
- `dev`에 들어간 마이그레이션 파일은 이름, 내용, 주석을 고치지 않는다. 고칠 것이 있으면 새 마이그레이션을 더한다.
- 이미 있는 테이블에 인덱스를 더할 때는 `CREATE INDEX CONCURRENTLY` 한 문장만 담은 파일을 따로 만든다.
- 배포 중에는 이전 버전과 새 버전이 함께 돈다. 새 컬럼은 `NULL`을 허용하거나 기본값을 둔다. 컬럼과 테이블은 그것을 쓰는 코드가 배포에서 빠진 뒤의 PR에서 지운다.
- `src/main/generated`는 손으로 고치거나 합치지 않는다. 충돌하면 `dev`의 파일을 받고 `git fetch origin dev` 뒤에 `./gradlew jooqCodegen`으로 다시 만든다. 이 작업은 마이그레이션이 `origin/dev`와 맞는지도 검사한다. 통합 브랜치로 보내는 작업은 `./gradlew jooqCodegen -PmigrationBase=origin/integration/buzzet-refactoring`으로 기준을 바꾼다.
- 조회에 jOOQ `asterisk()`를 쓰지 않고 `fields()`나 `selectFrom`을 쓴다. jOOQ는 결과를 순서로 꺼내므로, `테이블.*`로 읽는 이전 버전은 컬럼이 늘면 뒤 테이블의 값을 밀려 읽는다.
