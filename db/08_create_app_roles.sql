-- =========================================
-- 08_create_app_roles.sql
-- 実行場所：Supabase の SQL Editor（表の持ち主 postgres として、管理担当が1回だけ実行する。全員共通のDBなので各自では実行しない）
--          手元の Docker（local-db）では、表の持ち主 creepy_local として流す（local-db/README.md を見る）
--          表の持ち主（この SQL を流す人）は、スーパーユーザーでなくてもよい。
--          ALTER DEFAULT PRIVILEGES は、この SQL を流した人が作る表に効く。
-- 内容：アプリ用の DB ユーザーを2つ作り、creepy スキーマの権限を絞って付ける
--   creepy_app      ：creepy の全表を読み書きできる（SELECT・INSERT・UPDATE・DELETE）。連番の USAGE・SELECT も付ける。
--                     表の作成・削除・TRUNCATE は付けない（アプリは JPA で表を更新するため、表全体の読み書きは付ける）
--   creepy_readonly ：creepy の全表を読むだけ（書き込み不可）。
--                     USERS は PASSWORD_HASH を、RESET_TOKENS は TOKEN を読めない（隠す列を除いた列ごとの許可）
--   どちらも、スーパーユーザー・DB の作成・ロールの作成・RLS の回避は持たない
--   強い権限が付いているときは、この SQL は止まる（ALTER ROLE で強い権限を指定しない。持ち主が一般ユーザーだと権限エラーになるため）
--
-- ※ パスワードはこのファイルに書かない。ロールはパスワードなしで作られる。
--
-- ===== リーダーが Supabase で行う手順（この順に行う。パスワードの値はここに書かない） =====
-- ① Supabase の SQL Editor（表の持ち主 postgres）で、このファイルの全体を流す。
--    2回流してもエラーにならない。ロールはパスワードなしで作られるので、この時点ではアプリはつながらない。
-- ② SQL Editor で、決めたパスワードを使って次の SQL を流す（決めた値は、チームの連絡帳にだけ書く）
--      ALTER ROLE creepy_app WITH PASSWORD '（決めた値）';
--    creepy_readonly は、調べる用に必要なときだけ、同じ形で流す
--      ALTER ROLE creepy_readonly WITH PASSWORD '（決めた値）';
-- ③ 流したあとの確かめ方（SQL Editor は、複数の文を一度に流すと最後の文の結果しか出ないことがあるため、次の SELECT は1つずつ別々に流す）
--    ・ロールの強い権限の確認：次の SELECT の結果で、rolsuper・rolcreatedb・rolcreaterole・rolbypassrls がすべて false、rolcanlogin が true なら正しい
--      SELECT rolname, rolsuper, rolcreatedb, rolcreaterole, rolbypassrls, rolcanlogin
--      FROM pg_roles
--      WHERE rolname IN ('creepy_app', 'creepy_readonly');
--    ・権限の確認（SET ROLE は使わない。Supabase では SET ROLE 自体が権限で止まることがあり、表の権限エラーと区別がつかないため）
--      次の SELECT を1つだけ流す。1行の結果の各列が、行末の「-- 」の期待値どおりなら正しい
--      SELECT
--        has_column_privilege('creepy_readonly', 'creepy.users', 'password_hash', 'SELECT') AS ro_users_password_hash,        -- false
--        has_column_privilege('creepy_readonly', 'creepy.users', 'email', 'SELECT') AS ro_users_email,                        -- true
--        has_column_privilege('creepy_readonly', 'creepy.reset_tokens', 'token', 'SELECT') AS ro_reset_tokens_token,          -- false
--        has_column_privilege('creepy_readonly', 'creepy.reset_tokens', 'expires_at', 'SELECT') AS ro_reset_tokens_expires_at, -- true
--        has_table_privilege('creepy_readonly', 'creepy.users', 'INSERT') AS ro_users_insert,                                 -- false
--        has_table_privilege('creepy_app', 'creepy.users', 'SELECT') AS app_users_select,                                     -- true
--        has_table_privilege('creepy_app', 'creepy.users', 'INSERT') AS app_users_insert,                                     -- true
--        has_table_privilege('creepy_app', 'creepy.users', 'TRUNCATE') AS app_users_truncate,                                 -- false
--        has_schema_privilege('creepy_app', 'creepy', 'CREATE') AS app_creepy_create,                                         -- false
--        has_schema_privilege('creepy_app', 'public', 'CREATE') AS app_public_create,                                         -- false
--        has_schema_privilege('creepy_readonly', 'creepy', 'CREATE') AS ro_creepy_create,                                     -- false
--        has_schema_privilege('creepy_readonly', 'public', 'CREATE') AS ro_public_create;                                     -- false
-- ④ チームの連絡帳（Discord など）に、ユーザー名（creepy_app.<プロジェクトID>）とパスワードを書いて共有する。
--    各自は、自分の環境変数 DB_USERNAME と DB_PASSWORD を、この値に切り替えて起動する（README の「必要な環境変数」の節）
-- ⑤ うまくいかないときは、各自の環境変数を元に戻す：DB_USERNAME を postgres.<プロジェクトID>、DB_PASSWORD を今までの共有のパスワードに戻す。
--    creepy_app・creepy_readonly は消さなくてよい。戻したらリーダーに知らせる
--
-- ※ 接続のユーザー名は、共有の接続口（プーラー）では creepy_app.<プロジェクトID> の形で書く（README の環境変数の節を見る）
-- ※ 後から creepy の表に列を足したら、creepy_readonly の列の許可を足し直す（足した列は自動では見えない）。
--    例：GRANT SELECT (新しい列名) ON 表名 TO creepy_readonly;
--    USERS・RESET_TOKENS に列を足したときも、隠すべき列でなければ同じように足す
-- ※ 後から作る表には、末尾の ALTER DEFAULT PRIVILEGES で同じ権限が付く。
--    表を作る人（この SQL を流した人）が作った表に効く。別の人が作る表には効かないので、その人の名前で FOR ROLE を付けて流す
--    creepy_readonly は、新しい表の全列が読めるようになる。列に秘密がある表は、この SQL の列ごとの許可の形に直す
-- ※ 2回実行してもエラーにならない（すでにある場合は何もしない・そろえ直すだけ）
-- ※ 全体を1つの取引（BEGIN ... COMMIT）で囲んでいる。途中で止まったら、すべて取り消される
-- =========================================

BEGIN;

-- 1. ロールを作る（無いときだけ）。CREATE ROLE には IF NOT EXISTS が無いので DO で囲む
--    CREATE ROLE で強い権限を付けない（false の指定は、持ち主が一般ユーザーでも通る）
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'creepy_app') THEN
    CREATE ROLE creepy_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
  END IF;
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'creepy_readonly') THEN
    CREATE ROLE creepy_readonly LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
  END IF;
END
$$;

-- 1b. 2つのロールに強い権限が付いていないことを確かめる（付いていたら止める）
--     ALTER ROLE で強い権限を外すことはしない（持ち主が一般ユーザーだと、ALTER ROLE は権限エラーになるため）
--     強い権限が付いているときは、スーパーユーザーで外してから、この SQL を流し直す
--     LOGIN が無いときも止める（アプリがつなげないため）
DO $$
DECLARE
  r RECORD;
BEGIN
  FOR r IN
    SELECT rolname, rolsuper, rolcreatedb, rolcreaterole, rolbypassrls, rolcanlogin
    FROM pg_roles
    WHERE rolname IN ('creepy_app', 'creepy_readonly')
  LOOP
    IF r.rolsuper OR r.rolcreatedb OR r.rolcreaterole OR r.rolbypassrls THEN
      RAISE EXCEPTION '% に強い権限（SUPERUSER・CREATEDB・CREATEROLE・BYPASSRLS のどれか）が付いています。スーパーユーザーで外してから、この SQL を流し直してください', r.rolname;
    END IF;
    IF NOT r.rolcanlogin THEN
      RAISE EXCEPTION '% に LOGIN が付いていません。スーパーユーザーで ALTER ROLE % LOGIN を流してから、この SQL を流し直してください', r.rolname, r.rolname;
    END IF;
  END LOOP;
END
$$;

-- 2. creepy スキーマを使う権限（USAGE だけ。中に作る権限は付けない）
GRANT USAGE ON SCHEMA creepy TO creepy_app, creepy_readonly;

-- 3. 表を作る権限を明示的に取り消す（public と creepy の両方）
--    PUBLIC に付いている権限は、この SQL では変えない（共有の DB の他の利用者に影響するため）。
--    PostgreSQL 15 以降は、PUBLIC には public スキーマへの CREATE 権限が初めから無い（PostgreSQL 15 のリリースノート）。
REVOKE CREATE ON SCHEMA public FROM creepy_app, creepy_readonly;
REVOKE CREATE ON SCHEMA creepy FROM creepy_app, creepy_readonly;

-- 4. creepy_app：creepy の全表の読み書き（TRUNCATE・REFERENCES・TRIGGER は付けない）
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA creepy TO creepy_app;
--    連番（IDENTITY の裏側の sequence）の USAGE・SELECT（INSERT で ID を採番するために必要）
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA creepy TO creepy_app;

-- 5. creepy_readonly：creepy の全表を読むだけ（いったん全表に付ける。次の手順で USERS と RESET_TOKENS は外す）
--    同じ取引の中で外すので、外すまでの間は他の利用者からは見えない
GRANT SELECT ON ALL TABLES IN SCHEMA creepy TO creepy_readonly;

-- 6. creepy_readonly：USERS と RESET_TOKENS は表全体の許可を外し、隠さない列だけを列ごとに許可する
--    表全体の許可を残したまま列を取り消しても効かない（PostgreSQL の GRANT の説明）ため、
--    先に表全体の許可を外し、そのあとに列ごとの許可を付ける
--    USERS：PASSWORD_HASH を除く列 ／ RESET_TOKENS：TOKEN を除く列
REVOKE SELECT ON creepy.USERS, creepy.RESET_TOKENS FROM creepy_readonly;
GRANT SELECT (USER_ID, EMAIL, NAME, ROLE, CREATED_AT, UPDATED_AT, DELETED_AT) ON creepy.USERS TO creepy_readonly;
GRANT SELECT (TOKEN_ID, USER_ID, EXPIRES_AT, USED_AT, CREATED_AT) ON creepy.RESET_TOKENS TO creepy_readonly;

-- 7. 後から作る表・連番にも同じ権限が付くようにする（この SQL を流した人が作るものに効く）
ALTER DEFAULT PRIVILEGES IN SCHEMA creepy GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO creepy_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA creepy GRANT USAGE, SELECT ON SEQUENCES TO creepy_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA creepy GRANT SELECT ON TABLES TO creepy_readonly;

-- 確認用：2つのロールの強い権限が false になっていれば成功（rolcanlogin は true）
SELECT rolname, rolsuper, rolcreatedb, rolcreaterole, rolbypassrls, rolcanlogin
FROM pg_roles
WHERE rolname IN ('creepy_app', 'creepy_readonly');

COMMIT;
