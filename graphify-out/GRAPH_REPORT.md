# Graph Report - main  (2026-12-02)

## Corpus Check
- Corpus is ~42,568 words - fits in a single context window. You may not need a graph.

## Summary
- 1266 nodes · 3502 edges · 57 communities (28 shown, 29 thin omitted)
- Extraction: 89% EXTRACTED · 11% INFERRED · 0% AMBIGUOUS · INFERRED: 370 edges (avg confidence: 0.85)
- Token cost: 0 input · 0 output

## Community Hubs (Navigation)
- 認証と管理者の画面
- ログインと共通設定
- ChatGPTサインインとプラン下書き
- ヒアリング回答の保存
- プランの表示と状態
- ビジュアル診断(visual_images)
- こだわりタグ
- AI深掘りチャット(ai_chat_messages)
- ヒアリング編集と回答
- サインイン情報の保存
- 料金マスタ(price_master)
- セキュリティ設定
- AI例外
- ChatGPT登録
- OAuthの窓口
- 管理者ダッシュボードと評価
- プランナーとのチャット
- AI深掘りの部品
- トップ画面(ハブ)
- Repository群
- ビジュアル画像の取得
- プランのAI下書き
- トークン管理
- サインインのコールバック
- 添付ファイル(files)
- 自動サインイン
- 会員情報管理(P-19)
- その他 30
- その他 31
- その他 32
- その他 33
- その他 34
- その他 35
- その他 36
- その他 37
- その他 38
- その他 39
- その他 40
- その他 41
- その他 42
- その他 43
- その他 44
- その他 46
- その他 47
- その他 48
- その他 49
- その他 50
- その他 51
- その他 52

## God Nodes (most connected - your core abstractions)
1. `LoginUser` - 60 edges
2. `OnboardingAnswer` - 52 edges
3. `Plan` - 46 edges
4. `ChatGptCredentialStore` - 39 edges
5. `User` - 37 edges
6. `ChatService` - 32 edges
7. `OnboardingAnswerRepository` - 31 edges
8. `ChatGptAiClient` - 30 edges
9. `HearingVisualService` - 30 edges
10. `PriceMaster` - 30 edges

## Surprising Connections (you probably didn't know these)
- `ResetToken` --maps_to_table--> `TABLE reset_tokens`  [EXTRACTED]
  java/com/creepycode/auth/entity/ResetToken.java → db/01_create_tables.sql
- `PriceMaster` --maps_to_table--> `TABLE price_master`  [EXTRACTED]
  java/com/creepycode/plan/entity/PriceMaster.java → db/01_create_tables.sql
- `User` --maps_to_table--> `TABLE users`  [EXTRACTED]
  java/com/creepycode/auth/entity/User.java → db/01_create_tables.sql
- `ChatFile` --maps_to_table--> `TABLE files`  [EXTRACTED]
  java/com/creepycode/chat/entity/ChatFile.java → db/01_create_tables.sql
- `Message` --maps_to_table--> `TABLE messages`  [EXTRACTED]
  java/com/creepycode/chat/entity/Message.java → db/01_create_tables.sql

## Import Cycles
- None detected.

## Communities (57 total, 29 thin omitted)

### Community 0 - "認証と管理者の画面"
Cohesion: 0.05
Nodes (21): AdminDashboardController, AdminMemberController, PasswordResetController, RegisterController, PasswordResetRequestForm, LoginUser, ChatAttachments, ChatController (+13 more)

### Community 1 - "ログインと共通設定"
Cohesion: 0.06
Nodes (7): LoginController, DemoLoginForm, LoginForm, LoginService, ChatUploadLimitResolver, StartupPortLogger, DeepDiveUploadResolver

### Community 2 - "ChatGPTサインインとプラン下書き"
Cohesion: 0.06
Nodes (21): ChatGptSignInException, IdTokenVerifier, VerifiedIdToken, PlanDraft, Item, PlanDraftJson, ParsedPlan, PlanItem (+13 more)

### Community 3 - "ヒアリング回答の保存"
Cohesion: 0.07
Nodes (9): OnboardingAnswer, HearingBasicInfoService, SaveResult, SaveStatus, INVALID, NOT_READY, SAVED, PlanMaterial (+1 more)

### Community 4 - "プランの表示と状態"
Cohesion: 0.06
Nodes (20): MyPlanView, Item, Point, PlannerPlanRow, Plan, PlanStatus, AGREED, CREATING (+12 more)

### Community 6 - "ビジュアル診断(visual_images)"
Cohesion: 0.06
Nodes (25): TABLE visual_images, VisualImageView, VisualQuestionView, VisualImage, ImageTags, VisualDetail, CHIC_CLASSIC, CHIC_MODERN (+17 more)

### Community 7 - "こだわりタグ"
Cohesion: 0.08
Nodes (22): TagView, HearingTag, DECIDED_ATTIRE, DECIDED_FAMILY, DECIDED_FLOWERS, DECIDED_FOOD, DECIDED_HOSPITALITY, DECIDED_PHOTO (+14 more)

### Community 8 - "AI深掘りチャット(ai_chat_messages)"
Cohesion: 0.08
Nodes (6): TABLE ai_chat_messages, AiAttachment, ChatTurn, DummyAiClient, AiChatMessage, ChatReply

### Community 9 - "ヒアリング編集と回答"
Cohesion: 0.14
Nodes (7): ArchetypeCardView, OnboardingAnswerRepository, HearingAnswerEditService, HearingService, PlanRepository, HubStateService, PlanGenerationService

### Community 10 - "サインイン情報の保存"
Cohesion: 0.12
Nodes (4): ChatGptCredentialStore, StoredCredentials, StoredHostId, CredentialProtector

### Community 14 - "AI例外"
Cohesion: 0.19
Nodes (3): ChatGptAiClient, UnauthorizedException, AiException

### Community 15 - "ChatGPT登録"
Cohesion: 0.14
Nodes (4): ChatGptAuthAttempt, ChatGptRegistration, ChatGptSignInResult, PkceCodes

### Community 16 - "OAuthの窓口"
Cohesion: 0.13
Nodes (7): ChatGptEndpoints, ChatGptOAuthClient, RefreshException, Kind, FAILED, INVALID_CLIENT, REJECTED

### Community 17 - "管理者ダッシュボードと評価"
Cohesion: 0.11
Nodes (4): AdminDashboardSummary, AdminDashboardService, PlannerEvaluation, PlannerEvaluationRepository

### Community 20 - "AI深掘りの部品"
Cohesion: 0.17
Nodes (7): AiClient, HearingAnswerItemView, VisualSummaryView, TasteResult, AiChatMessageRepository, ArchetypeMasterRepository, AiChatService

### Community 21 - "トップ画面(ハブ)"
Cohesion: 0.13
Nodes (13): TopController, HubMenuItem, NextAction, ProgressStep, HubState, Stage, ASSIGNED, CREATING (+5 more)

### Community 27 - "添付ファイル(files)"
Cohesion: 0.20
Nodes (3): TABLE files, ChatFile, ChatFileRepository

### Community 28 - "自動サインイン"
Cohesion: 0.20
Nodes (3): ChatGptAutoSignIn, ChatGptConfig, ChatGptSignIn

### Community 29 - "会員情報管理(P-19)"
Cohesion: 0.18
Nodes (3): AdminMemberListItem, MemberRepository, AdminMemberService

### Community 32 - "その他 32"
Cohesion: 0.17
Nodes (5): ChatFileDownload, StoredFileType, JPEG, PDF, PNG

### Community 33 - "その他 33"
Cohesion: 0.16
Nodes (3): Message, MessageRepository, TransactionSynchronization

### Community 34 - "その他 34"
Cohesion: 0.27
Nodes (13): addBubble(), buildFormData(), buildHeaders(), clearFile(), hideError(), hideGuide(), scrollToLatest(), selectedFile() (+5 more)

### Community 35 - "その他 35"
Cohesion: 0.22
Nodes (4): UserRepository, LoginUserDetailsService, PlannerDashboardController, PlannerDashboardService

### Community 36 - "その他 36"
Cohesion: 0.15
Nodes (4): UserRole, ADMIN, CUSTOMER, PLANNER

### Community 37 - "その他 37"
Cohesion: 0.26
Nodes (3): WindowsDpapiProtector, ProcessStarter, Result

### Community 38 - "その他 38"
Cohesion: 0.21
Nodes (5): AdminMemberEditForm, UpdateResult, EMAIL_TAKEN, NOT_FOUND, SAVED

### Community 42 - "その他 42"
Cohesion: 0.26
Nodes (12): TABLE app_evaluations, TABLE conversation_logs, TABLE eval_comments, TABLE messages, TABLE onboarding_answers, TABLE plan_options, TABLE plan_revisions, TABLE planner_evaluations (+4 more)

### Community 43 - "その他 43"
Cohesion: 0.22
Nodes (3): ChatMessageRow, ChatScreen, PlannerChatScreen

## Knowledge Gaps
- **83 isolated node(s):** `SAVED`, `NOT_FOUND`, `EMAIL_TAKEN`, `CUSTOMER`, `PLANNER` (+78 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 297 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **29 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `HearingVisualService` connect `ビジュアル画像の取得` to `認証と管理者の画面`, `ヒアリング回答の保存`, `ビジュアル診断(visual_images)`, `ヒアリング編集と回答`, `AI深掘りの部品`, `プランのAI下書き`?**
  _High betweenness centrality (0.046) - this node is a cross-community bridge._
- **What connects `SAVED`, `NOT_FOUND`, `EMAIL_TAKEN` to the rest of the system?**
  _83 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `認証と管理者の画面` be split into smaller, more focused modules?**
  _Cohesion score 0.05313439244310863 - nodes in this community are weakly interconnected._
- **Why does `Plan` connect `プランの表示と状態` to `認証と管理者の画面`, `ヒアリング編集と回答`, `その他 42`, `その他 43`, `Entityとテーブル`, `プランナーとのチャット`, `Repository群`, `会員情報管理(P-19)`?**
  _High betweenness centrality (0.042) - this node is a cross-community bridge._
- **Should `ログインと共通設定` be split into smaller, more focused modules?**
  _Cohesion score 0.06247086247086247 - nodes in this community are weakly interconnected._
- **Why does `AiException` connect `AI例外` to `認証と管理者の画面`, `AI接続(ChatGPT)`, `AI深掘りチャット(ai_chat_messages)`, `ヒアリング編集と回答`, `AI深掘りの部品`, `トークン管理`?**
  _High betweenness centrality (0.041) - this node is a cross-community bridge._
- **Should `ChatGPTサインインとプラン下書き` be split into smaller, more focused modules?**
  _Cohesion score 0.06400409626216078 - nodes in this community are weakly interconnected._