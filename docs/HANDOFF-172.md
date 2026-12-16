# Issue #172 引継書 — プランの閲覧・更新と AI に渡す情報
2026-12-16 JST ｜ youkun1505-stack ｜ [Issue #172](https://github.com/youkun1505-stack/Creepy-Code/issues/172)

**再開地点は F-2 のテスト7件です。** 作業ブランチ `feature/172-plan-access-control`、取り込み先 `develop`。分岐元 ca64c53、実装保存 2ec134b（既存の変更41ファイル）。この引継書を次のコミットに含めました。作成時点で GitHub 認証が通らず Push 未完了。PR・取り込みも未実施です。ローカル専用の作業メモ .ai-tmp/feature-172-plan-access-control/task.md の要点も以下に収録しました。

## 1. 別 PC で再開する
Git、Java 17、PowerShell を用意します。元 PC で先に送信できる場合は、元の Creepy-Code 直下で GitHub に書き込めるアカウントを使って次を実行します。

```powershell
git branch --show-current
git push -u origin feature/172-plan-access-control
```

送信済みなら別 PC で次の1行を実行し、Creepy-Code に移動します。

```powershell
git clone -b feature/172-plan-access-control https://github.com/youkun1505-stack/Creepy-Code.git
```

**未送信のまま移る場合** は 172.bundle を別 PC の空フォルダに置き、そこで次を実行します。差分形式なので履歴を省略せず clone します。先に同名ブランチが公開されていたら上の送信済み手順を使い、履歴を照合してください。

```powershell
git clone https://github.com/youkun1505-stack/Creepy-Code.git
Set-Location Creepy-Code
git bundle verify ../172.bundle
git fetch ../172.bundle refs/heads/feature/172-plan-access-control
git switch -c feature/172-plan-access-control FETCH_HEAD
git log -2 --oneline
git status -sb
git push -u origin feature/172-plan-access-control
```

各操作が成功してから次へ進みます。直近にこの文書と 2ec134b があることを確認します。git rev-parse HEAD と git ls-remote origin refs/heads/feature/172-plan-access-control の先頭の値が一致すれば送信済みです。作業前に AGENTS.md を読み、チーム手順で .githooks を有効にしてください。DB や個人の接続設定はバンドルに入りません。

## 2. コードで確認した進捗
行番号は 2ec134b。Java は bridal-app/src/main/java/com/creepycode 以下、テストは src/test/java 側です。

- **F-1 実装済み、実DB未確認**。現在の担当は PLANS.PLANNER_ID の1人。AdminPlanAssignService.assign が旧担当の終了と新担当を PLAN_ASSIGNMENTS に記録します。過去の担当に権限は残しません。PlanAccessService の requireAssignedPlan・requireCustomerPlan・findCustomerLatestPlan 等が役割、未削除、担当または所有者を確認。PlanAccessServiceTest:41–125 で他人のID、未担当、元担当、削除済み等を検証しています。
- SecurityConfig で /plan/myplan/**、/plan/generating/**、POST /plan/simulation/price-revision/update を顧客専用に制限。GET /plan/simulation はプランナー利用を維持。管理者の全件閲覧、履歴表示画面の追加、RLS は今回の対象外です。
- **F-2 実装あり、検証途中**。PlannerDashboardService:42、PlannerPlanDetailService:78–135、PlannerAiChatService:71、ChatService:192–200 が共通判定を使用。プランナー向け AI 画面は PlannerAiChatController:56 の findSummary と PlannerPlanSummary で表示用データを取得し、会話履歴の不要な読み込みを避けています（#107、PR #238 の残件）。
- 顧客側は PriceRevisionService:54–79、EvaluationService:63、HearingAnswerEditService:38,55、HubStateService:39、MyPlanService:98,153、PlanGenerationService:65,111,120 に適用。MyPlanService:111 と PlanGenerationService:144 に取得済み ID の再読込が残ります。再読込までに所有者が変わるケースと、外部入力の ID を直接使っていないかをレビューしてください。
- **F-3 状態別対応は未着手**。[#234](https://github.com/youkun1505-stack/Creepy-Code/issues/234) の顧客向け AiChatService.describePlan:372 は既に MyPlanService.findPlan → buildView → readable を利用します。今回の変更で共通判定を間接的に通りますが、下記の送信内容の切り替えは未確認です。

## 3. 最初に直すテスト
変更対象22クラスで399件中392件成功、失敗1、エラー6、スキップ0。Windows で Mockito の自動接続が拒否されたため、再試行時は mockito-core-5.17.0.jar を -javaagent で指定しました。全体テストも再実行し、1,232件中1,225件成功、失敗1、エラー6、スキップ0。未通過は下記と同じ7件です。今回の保存時にアプリやテストの内容は変更していません。

1. PlannerAiChatServiceTest:179 の「顧客の氏名とメールは読まず指示文にも入らない」で NoInteractionsWanted。PlanAccessService.isActiveUser:99 がプランナーの有効性を UserRepository で確認したためです。担当者確認の呼び出しだけを明示的に検証し、顧客情報の取得禁止と指示文に氏名・メールがない検証を維持してください。
2. PlannerPlanDetailServiceTest:188,276,314,349,469,560 は findById の設定が使われず UnnecessaryStubbingException。OTHER_PLANNER_ID を有効な PLANNER として返す準備を確認し、プランの担当 ID と異なるため拒否されるところまで通します。本文・会話・履歴の読み書きがないことも確認し、未使用設定の警告を一括で無効にしないでください。
3. 以下を bridal-app で順に実行します。全体の結果は target/surefire-reports で確認します。

```powershell
Set-Location bridal-app
.\mvnw.cmd "-Dtest=PlannerAiChatServiceTest,PlannerPlanDetailServiceTest,PlanAccessServiceTest" test
.\mvnw.cmd -q test
```

## 4. その後の作業
1. 取得時点の origin/develop は 62b391c で分岐元から8コミット先です。MyPlanService、PlannerAiChatService、PlannerPlanDetailService と各テスト、db/01_create_tables.sql の計7ファイルが両側で変更されています。git fetch origin 後に差分を比較し、AGENTS.md の手順で取り込みを相談してください。今回の保存では統合していません。
2. **担当割り当てを試す前に** 新規DBは db/01_create_tables.sql の定義を確認。既存ローカルDBは db/12_create_plan_assignments.sql（2026-12-16 に 11 から付け直した。11 は #203 の 11_add_plans_editing_columns.sql） を適用し、既存担当の移行、交代後に未終了の履歴が1件、元担当が閲覧不可となることを確認します。共有 Supabase は管理担当が一度だけ適用します。今回は SQL 実行・画面確認をしていません。
3. F-3 では本人の最新プランだけを使い、次の表を AiChatServiceTest・AiChatDeepDiveTest で検証します。

|状態|AI に渡すプラン情報|
|---|---|
|CUSTOMER_DRAFT_REVIEW / PLANNER_ASSIGNING|AI_DRAFT と VALUE_SUMMARY|
|PLANNER_PREPARING / CREATING / プランなし|なし|
|CUSTOMER_REVIEWING / AGREED|字数制限付き PLANNER_PLAN|

4. 他人の内容・氏名・メールを送信せず、AI の応答やプラン本文をログに残さないことを確認。deepdive.html の #aiNotice と DeepDiveModeControllerTest を照合します。#108・#109 は別作業です。
5. 全テストと別担当のレビュー後、develop 向け PR で #172・#107・#234 の対応範囲と DB 適用状況を共有し、CI bridal-app-test の結果を確認します。
