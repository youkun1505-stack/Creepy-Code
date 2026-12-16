-- =========================================
-- 11_add_plans_editing_columns.sql
-- 実行場所：Supabase の SQL Editor（DB の担当が1回だけ実行する。全員共通のDBなので各自では実行しない）
-- 内容：PLANS に、担当プランナーの作業中の版の列（EDITING_AI_DRAFT・EDITING_VALUE_SUMMARY）を足す
--       01_create_tables.sql の PLANS と同じ列にそろえる。01 で PLANS を作った後に実行する
--
-- ※ 2026-12-16 に Issue #203 で追加すると決めた。
--   P-16 でプランナーが保存した内容が、「提出」の前にお客様の画面（P-12・P-10）に出ないようにするため。
--   P-16 の保存はこの列に書き、「提出」のときに AI_DRAFT・VALUE_SUMMARY へ写して、この列を空に戻す。
-- ※ アプリ（feature/203 の変更）を develop に取り込む前に流す。列が無いままアプリを起動すると、
--   プランを読む処理がすべて失敗する（共有の DB なので全員が止まる）。
-- ※ PLANS は creepy_app・creepy_readonly とも表全体で許可しているので、列の許可の足し直しは要らない
--   （列ごとに許可しているのは USERS・RESET_TOKENS だけ。08_create_app_roles.sql）。
-- ※ もう一度実行しても失敗しないように、ADD COLUMN IF NOT EXISTS を使っている
-- =========================================

-- テーブルは creepy スキーマに置く（00_create_schema.sql で作成済みであること）
SET search_path TO creepy;

-- PLANS に作業中の版の列を足す（NULL 可。プランナーが保存する前と、提出したあとは NULL）
ALTER TABLE PLANS ADD COLUMN IF NOT EXISTS EDITING_AI_DRAFT TEXT;
ALTER TABLE PLANS ADD COLUMN IF NOT EXISTS EDITING_VALUE_SUMMARY TEXT;

COMMENT ON COLUMN PLANS.EDITING_AI_DRAFT IS '担当プランナーが P-16 で直している大枠（作業中の版）【新設】。お客様には出さない。提出のときに AI_DRAFT へ写して NULL に戻す';
COMMENT ON COLUMN PLANS.EDITING_VALUE_SUMMARY IS '担当プランナーが P-16 で直している価値観の要点（作業中の版）【新設】。お客様には出さない。提出のときに VALUE_SUMMARY へ写して NULL に戻す';

-- 確認用：EDITING_AI_DRAFT・EDITING_VALUE_SUMMARY の2行が、データ型 text・NULL 可で出ていれば成功
SELECT column_name, data_type, is_nullable
FROM information_schema.columns
WHERE table_schema = 'creepy' AND table_name = 'plans'
  AND column_name IN ('editing_ai_draft', 'editing_value_summary')
ORDER BY column_name;
