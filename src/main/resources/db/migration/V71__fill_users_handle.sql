-- 이미 공개된 이름만 재료로 쓴다. 이메일은 개인 정보라 쓰지 않는다.
WITH handle_candidates AS (
    SELECT
        id,
        lower(name) AS handle,
        ROW_NUMBER() OVER (PARTITION BY lower(name) ORDER BY created_at_utc, id) AS candidate_order
    FROM users
    WHERE handle IS NULL
      AND lower(name) ~ '^[a-z0-9][a-z0-9._-]{1,28}[a-z0-9_-]$'
      AND lower(name) NOT IN (
          'admin', 'administrator', 'buzzet', 'techtaurant', 'official', 'support', 'system', 'everyone', 'here'
      )
)
UPDATE users
SET handle = handle_candidates.handle
FROM handle_candidates
WHERE users.id = handle_candidates.id
  AND handle_candidates.candidate_order = 1;

UPDATE users SET handle = DEFAULT WHERE handle IS NULL;
