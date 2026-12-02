-- 共有 DB の管理担当が、実行前に対象件数を確認してから実行する。
-- 次の確認用 SELECT が 1 件のときだけ、続く更新 SQL を実行する。1 件以外なら中止する。
-- パスワードは BCrypt（強度10）のハッシュで保存する。平文やハッシュ生成関数は SQL に含めない。
SET search_path TO creepy;

SELECT COUNT(*) AS target_count
  FROM USERS
 WHERE EMAIL = 'admin@example.com'
   AND ROLE = 'ADMIN'
   AND DELETED_AT IS NULL;

BEGIN;

DO $$
DECLARE
    target_count BIGINT;
    changed_count BIGINT;
BEGIN
    SELECT COUNT(*) INTO target_count
      FROM USERS
     WHERE EMAIL = 'admin@example.com'
       AND ROLE = 'ADMIN'
       AND DELETED_AT IS NULL;

    IF target_count <> 1 THEN
        RAISE EXCEPTION '更新対象の管理者が 1 件ではありません（件数: %）。更新を中止します。', target_count;
    END IF;

    UPDATE USERS
       SET EMAIL = 'administrator@example.com',
           PASSWORD_HASH = '$2a$10$EPvrPUvsklkB/qmdKDW3POXXDQW6GtkaAK4bPU9r/TOibhPA74kKG',
           UPDATED_AT = CURRENT_TIMESTAMP
     WHERE EMAIL = 'admin@example.com'
       AND ROLE = 'ADMIN'
       AND DELETED_AT IS NULL;

    GET DIAGNOSTICS changed_count = ROW_COUNT;
    IF changed_count <> 1 THEN
        RAISE EXCEPTION '更新件数が 1 件ではありません（件数: %）。更新を中止します。', changed_count;
    END IF;
END $$;

COMMIT;
