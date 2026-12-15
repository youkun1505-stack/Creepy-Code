-- =========================================
-- 09_add_messages_message_type.sql
-- 実行場所：Supabase の SQL Editor（管理担当が1回だけ実行する。全員共通のDBなので各自では実行しない）
-- 内容：MESSAGES に MESSAGE_TYPE（メッセージの種類：TEXT＝普通の文章、PLAN＝送ったプランの要点）の列を追加する
--       01_create_tables.sql の MESSAGES と同じ列にそろえる。01 で MESSAGES を作った後に実行する
--
-- ※ 既存のメッセージは、DEFAULT 'TEXT' によりすべて TEXT（普通の文章）になる
-- ※ もう一度実行しても失敗しないように、ADD COLUMN IF NOT EXISTS を使っている
-- ※ この SQL を実行する前に、アプリの新しい版を動かすと、チャットの一覧・送信が失敗するおそれがある
--    （Entity が MESSAGE_TYPE の列を読むため。ddl-auto=none なので列は自動では増えない）
-- =========================================

-- テーブルは creepy スキーマに置く（00_create_schema.sql で作成済みであること）
SET search_path TO creepy;

-- MESSAGES に種類の列を足す（NOT NULL・既定値は TEXT）
ALTER TABLE MESSAGES ADD COLUMN IF NOT EXISTS MESSAGE_TYPE VARCHAR(20) NOT NULL DEFAULT 'TEXT';

COMMENT ON COLUMN MESSAGES.MESSAGE_TYPE IS 'メッセージの種類【新設】（TEXT＝普通の文章、PLAN＝「現在のプランを送る」で送ったプランの要点）。既定値は TEXT';

-- 確認用：MESSAGE_TYPE の行が、データ型 character varying・NULL 不可・既定値 'TEXT' で出ていれば成功
SELECT column_name, data_type, is_nullable, column_default
FROM information_schema.columns
WHERE table_schema = 'creepy' AND table_name = 'messages' AND column_name = 'message_type';
