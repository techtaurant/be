-- 지워진 글을 가리키는 알림을 지운다. 관리자 삭제 알림은 지워진 글을 가리키는 것이 정상이라 남긴다.
DELETE FROM notifications
USING notification_arguments argument
WHERE argument.notification_id = notifications.id
  AND argument.target_type = 'POST'
  AND notifications.type <> 'CONTENT_DELETED_BY_ADMIN'
  AND NOT EXISTS (SELECT 1 FROM posts WHERE posts.id = argument.target_id);

-- 삭제 표시된 댓글을 가리키는 알림을 지운다.
DELETE FROM notifications
USING notification_arguments argument, comments
WHERE argument.notification_id = notifications.id
  AND argument.target_type = 'COMMENT'
  AND comments.id = argument.target_id
  AND comments.deleted_at_utc IS NOT NULL;
