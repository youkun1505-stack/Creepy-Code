-- =========================================
-- 13_create_planner_chat_reads.sql
-- 実行場所：Supabase の SQL Editor（管理担当が1回だけ実行する。全員共通のDBなので各自では実行しない）
-- 内容：PLANNER_CHAT_READS（プランナーが最後にチャット（P-17）を開いた日時の記録）を作る
--       01_create_tables.sql の MESSAGES の後に足す表と同じ形にそろえる。01・08 の後に実行する（11・12 との順番は問わない）
--
-- ※ 2026-12-16 に、P-15 の「新着」の目印を出すために追加すると決めた（issue #209）
-- ※ この SQL を流す前にアプリの新しい版を動かすと、P-17 を開くときに失敗するおそれがある
--    （Entity が PLANNER_CHAT_READS の表を読み書きするため。ddl-auto=none なので表は自動では作られない）
-- ※ もう一度実行しても失敗しないように、CREATE TABLE IF NOT EXISTS を使っている
-- ※ 表を作ったあと、creepy_app（読み書き）と creepy_readonly（読むだけ）に権限を明示して付ける
--    （ALTER DEFAULT PRIVILEGES は、流した人によっては効かないため）
-- =========================================

-- テーブルは creepy スキーマに置く（00_create_schema.sql で作成済みであること）
SET search_path TO creepy;

-- PLANNER_CHAT_READS：1プランにつき1行。PLANNER_ID は、開いたときの担当プランナー
CREATE TABLE IF NOT EXISTS PLANNER_CHAT_READS (
    PLAN_ID              BIGINT NOT NULL,
    PLANNER_ID           BIGINT NOT NULL,
    LAST_READ_AT         TIMESTAMP NOT NULL,
    CONSTRAINT PK_PLANNER_CHAT_READS PRIMARY KEY (PLAN_ID),
    CONSTRAINT FK_PLANNER_CHAT_READS_PLAN_ID FOREIGN KEY (PLAN_ID) REFERENCES PLANS (PLAN_ID),
    CONSTRAINT FK_PLANNER_CHAT_READS_PLANNER_ID FOREIGN KEY (PLANNER_ID) REFERENCES USERS (USER_ID)
);

COMMENT ON TABLE PLANNER_CHAT_READS IS 'プランナーが最後にチャット（P-17）を開いた日時の記録（1プランにつき1行）';
COMMENT ON COLUMN PLANNER_CHAT_READS.PLAN_ID IS 'チャットのプラン（主キー・PLANS.PLAN_ID）';
COMMENT ON COLUMN PLANNER_CHAT_READS.PLANNER_ID IS '最後に開いたプランナー（担当が替わると今の担当と違うので、記録なしと同じに扱う）';
COMMENT ON COLUMN PLANNER_CHAT_READS.LAST_READ_AT IS '最後に開いた日時';

-- 権限：アプリ（creepy_app）は読み書き、調べる用（creepy_readonly）は読むだけ
GRANT SELECT, INSERT, UPDATE, DELETE ON PLANNER_CHAT_READS TO creepy_app;
GRANT SELECT ON PLANNER_CHAT_READS TO creepy_readonly;

-- 確認用：PLANNER_CHAT_READS の3列が、PLAN_ID・PLANNER_ID・LAST_READ_AT の順で、NULL 不可で出ていれば成功
SELECT column_name, data_type, is_nullable
FROM information_schema.columns
WHERE table_schema = 'creepy' AND table_name = 'planner_chat_reads'
ORDER BY ordinal_position;
