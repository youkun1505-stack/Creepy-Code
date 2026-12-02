-- =========================================
-- 07_add_plans_assigned_at.sql
-- 実行場所：Supabase の SQL Editor（管理担当が1回だけ実行する。全員共通のDBなので各自では実行しない）
-- 内容：PLANS に ASSIGNED_AT（プランナーを割り当てた日時）の列を追加する
--       01_create_tables.sql の PLANS と同じ列にそろえる。01 で PLANS を作った後に実行する
--
-- ※ 2026-12-01 に、管理者がプランナーを割り当てた日時を残すために追加すると決めた
--   （割り当て日時は、待ち時間の計算（設計書 6-11）や担当プランナーの一覧で使うため）
-- ※ もう一度実行しても失敗しないように、ADD COLUMN IF NOT EXISTS を使っている
-- =========================================

-- テーブルは creepy スキーマに置く（00_create_schema.sql で作成済みであること）
SET search_path TO creepy;

-- PLANS に割り当て日時の列を足す（NULL 可。割り当て前は NULL）
ALTER TABLE PLANS ADD COLUMN IF NOT EXISTS ASSIGNED_AT TIMESTAMP;

COMMENT ON COLUMN PLANS.ASSIGNED_AT IS 'プランナーを割り当てた日時【新設】（未割り当てはNULL）。割り当て時に設定する';

-- 確認用：ASSIGNED_AT の行が、データ型 timestamp without time zone・NULL 可で出ていれば成功
SELECT column_name, data_type, is_nullable
FROM information_schema.columns
WHERE table_schema = 'creepy' AND table_name = 'plans' AND column_name = 'assigned_at';
