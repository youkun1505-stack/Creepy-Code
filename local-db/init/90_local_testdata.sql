-- =========================================
-- 90_local_testdata.sql
-- 実行場所：手元の Docker の PostgreSQL だけ（local-db/compose.yaml の初回起動で、db/00〜06 のあとに自動で流れる）
-- 内容：手元で画面を試すためのテストデータを入れる
--
-- ※ 共有の Supabase（全員で使う DB）には絶対に流さない。このファイルは local-db/ の中だけで使う
-- ※ 初回の起動（データの場所が空のとき）だけ流れる。2回目以降の起動では流れない
--    もう一度流したいときは、local-db/README.md の「最初からやり直す」を行う
-- ※ ID（USER_ID など）は決め打ちせず、メールアドレスから引く
-- ※ 名前・文章・金額はすべて架空のテスト用。パスワードは README に書いてある平文（Password1）の BCrypt（強度10）
--
-- 入れるもの
--   ・新しいユーザー：planner2@example.com（担当していないプランナー）・customer2@example.com（担当が決まっていないプランを持つお客様）
--   ・customer@example.com のプラン1件：担当プランナーは planner@example.com。状態は PLANNER_PREPARING（担当が決まった後）
--   ・customer2@example.com のプラン1件：担当プランナーは NULL。状態は PLANNER_ASSIGNING（担当を決めている途中）
-- =========================================

-- テーブルは creepy スキーマに置く（db/00_create_schema.sql で作成済みであること）
SET search_path TO creepy;

-- ---------------------------------------------------------
-- 1. 新しいユーザー（パスワードは両方とも Password1）
-- ---------------------------------------------------------

-- 担当していないプランナー（ログインして、担当外のプランを開くと 404 になることを確かめる）
INSERT INTO USERS (EMAIL, PASSWORD_HASH, NAME, ROLE, CREATED_AT, UPDATED_AT)
VALUES ('planner2@example.com', '$2a$10$Doe64MqgRnwQTlUWTVOajO1FKgPQhci1lwggWx54FqFezfUNIpcIm', 'テスト 別プランナー', 'PLANNER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

-- 担当が決まっていないプランを持つお客様（「担当がまだ」の表示と、送信が拒まれることを確かめる）
INSERT INTO USERS (EMAIL, PASSWORD_HASH, NAME, ROLE, CREATED_AT, UPDATED_AT)
VALUES ('customer2@example.com', '$2a$10$Doe64MqgRnwQTlUWTVOajO1FKgPQhci1lwggWx54FqFezfUNIpcIm', 'テスト 別顧客', 'CUSTOMER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP);

-- ---------------------------------------------------------
-- 2. customer@example.com：担当プランナーが決まったプラン（PLANNER_PREPARING）
--    回答（ONBOARDING_ANSWERS）を1件入れて、そのプランの元にする
-- ---------------------------------------------------------
WITH new_answer AS (
    INSERT INTO ONBOARDING_ANSWERS (USER_ID, ARCHETYPE_ID, DESIRED_DATE, BUDGET, CREATED_AT)
    VALUES (
        (SELECT USER_ID FROM USERS WHERE EMAIL = 'customer@example.com'),
        (SELECT MIN(ARCHETYPE_ID) FROM ARCHETYPE_MASTER),
        DATE '2027-05-15',
        3000000,
        CURRENT_TIMESTAMP
    )
    RETURNING ANSWER_ID
)
INSERT INTO PLANS (USER_ID, PLANNER_ID, ANSWER_ID, STATUS, AI_DRAFT, VALUE_SUMMARY, PLANNER_PLAN, CREATED_AT, UPDATED_AT)
SELECT
    (SELECT USER_ID FROM USERS WHERE EMAIL = 'customer@example.com'),
    (SELECT USER_ID FROM USERS WHERE EMAIL = 'planner@example.com'),
    new_answer.ANSWER_ID,
    'PLANNER_PREPARING',
    -- AI_DRAFT・VALUE_SUMMARY は bridal-app の PlanDraftJson が読める JSON の形にする（マイプランで表示するため）
    '{"items":[
        {"key":"concept","proposal":"家族の笑顔があふれる、あたたかい式（テスト）","reason":"家族との時間を大切にしたい、という価値観から（テスト）"},
        {"key":"ceremony","proposal":"人前式（テスト）","reason":"家族や友人に見守られる形を望んでいるため（テスト）"},
        {"key":"venue","proposal":"少人数で過ごせる、落ち着いた会場（テスト）","reason":"会場の雰囲気を大切にしたいため（テスト）"},
        {"key":"guests","proposal":"親しい家族と友人、50名ほど（テスト）","reason":"招待する範囲の目安（テスト）"},
        {"key":"food","proposal":"季節の食材を使ったコース料理（テスト）","reason":"料理にこだわりたいため（テスト）"},
        {"key":"attire","proposal":"ドレスとタキシード（テスト）","reason":"式の雰囲気に合わせるため（テスト）"},
        {"key":"flowers","proposal":"白とグリーンを基調にした装花（テスト）","reason":"落ち着いた雰囲気にするため（テスト）"},
        {"key":"program","proposal":"両親への感謝の手紙の朗読（テスト）","reason":"家族への感謝の場面を入れたいため（テスト）"},
        {"key":"photo","proposal":"写真と動画の両方を残す（テスト）","reason":"後から家族で見返せるようにするため（テスト）"},
        {"key":"gifts","proposal":"ゲストが過ごしやすい席の配置（テスト）","reason":"ゲストに負担をかけないため（テスト）"},
        {"key":"budget","proposal":"料理と会場にかける割合を多めにする（テスト）","reason":"大事にしたい部分に予算を寄せるため（テスト）"}
    ]}',
    '{"important":[{"item":"家族との時間","reason":"家族と過ごす時間を一番大事にしたい（テスト）"}],
      "removable":[{"item":"装飾の数","reason":"多すぎると落ち着かないため（テスト）"}],
      "removalOrder":["装飾の数","引出物の種類"]}',
    '【テスト】担当プランナーが作る詳細プランのテスト用の文章です。',
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
FROM new_answer;

-- ---------------------------------------------------------
-- 3. customer2@example.com：担当が決まっていないプラン（PLANNER_ASSIGNING、PLANNER_ID は NULL）
-- ---------------------------------------------------------
WITH new_answer AS (
    INSERT INTO ONBOARDING_ANSWERS (USER_ID, ARCHETYPE_ID, DESIRED_DATE, BUDGET, CREATED_AT)
    VALUES (
        (SELECT USER_ID FROM USERS WHERE EMAIL = 'customer2@example.com'),
        (SELECT MIN(ARCHETYPE_ID) FROM ARCHETYPE_MASTER),
        NULL,
        NULL,
        CURRENT_TIMESTAMP
    )
    RETURNING ANSWER_ID
)
INSERT INTO PLANS (USER_ID, PLANNER_ID, ANSWER_ID, STATUS, AI_DRAFT, VALUE_SUMMARY, PLANNER_PLAN, CREATED_AT, UPDATED_AT)
SELECT
    (SELECT USER_ID FROM USERS WHERE EMAIL = 'customer2@example.com'),
    NULL,
    new_answer.ANSWER_ID,
    'PLANNER_ASSIGNING',
    '【テスト】AI が作ったプランの雛形です（担当未定のテスト用）。',
    '【テスト】担当未定のテスト用の要約です。',
    NULL,
    CURRENT_TIMESTAMP,
    CURRENT_TIMESTAMP
FROM new_answer;
