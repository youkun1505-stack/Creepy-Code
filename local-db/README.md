# 手元専用のデータベース（Docker）の使い方

この資料は、**自分の PC の中だけで動く PostgreSQL（データベース）** を使って、アプリを試すための案内です。
画面の確認や、チャットのやり取りの確認を、チームで共有しているデータに影響を与えずに行えます。

---

## 大事な注意

- **共有の Supabase には流さないでください。** このフォルダの SQL は、手元の Docker の中だけで使うものです。
- **ここに書いた接続の値は共有のものではありません。** 共有の Supabase の接続先・ユーザー名・パスワードとは関係ありません。
  Supabase の値は、チームの連絡帳（Discord など）で共有されているものを使ってください。
- 手元専用のテストデータは、この PC の中にしか入りません。消えても、チームのデータには影響しません。

---

## 1. 準備

- Docker Desktop が入っていて、起動していること（初回は `postgres:17` のダウンロードが必要です）。
- 作業は、リポジトリのフォルダ（`CreepyCode`）の一番上で行ってください。

---

## 2. 起動する

PowerShell で次のように打ちます。

```powershell
docker compose -f local-db/compose.yaml up -d
```

- 初回は、データベースの作成と、テストデータの投入が自動で行われます。少し時間がかかります。
- 正しく流れたか確かめるには、次のように打ちます。エラー（ERROR）が出ていなければ大丈夫です。

```powershell
docker compose -f local-db/compose.yaml logs db
```

- 接続の場所は **`localhost:5433`** です（ほかの PostgreSQL の 5432 とは別の番号にしています）。
  この PC の中からだけつながります。

---

## 3. 止める

データは残したまま止めるときは、次のように打ちます。

```powershell
docker compose -f local-db/compose.yaml down
```

次に起動すると、前回の続きのデータで始まります。

---

## 4. 最初からやり直す

テストデータを作り直したいとき（データを全部消して、最初の状態に戻したいとき）は、次のように打ちます。

```powershell
docker compose -f local-db/compose.yaml down -v
```

- **必ず `-f local-db/compose.yaml` を付けてください。** 付けないと、ほかの Docker のデータまで消えるおそれがあります。
- `down -v` は、このフォルダの手元専用のデータだけを消します。
- 消したあとに、もう一度 `up -d` を打つと、最初の状態から作り直されます。
- 日本時間の設定（`TZ`・`PGTZ`）を変えたときや、時刻がずれているときも、この手順でやり直してください（テストデータの時刻は初回の起動で入るため）。

---

## 5. アプリを手元のデータベースにつないで起動する

PowerShell で、**1行ずつ** 次のように打ってください。
（環境によっては `.ps1` のスクリプトが動かないことがあるため、`.ps1` のファイルは使わず、1行ずつ打つ方法にしています。）

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5433/creepy_local"
$env:DB_USERNAME = "creepy_local"
$env:DB_PASSWORD = "creepy_local_only"
$env:APP_STORAGE_DIR = "$HOME\creepy-code-uploads-local"
cd bridal-app
.\mvnw.cmd spring-boot:run
```

- `APP_STORAGE_DIR` は、チャットで送った添付ファイルを保存するフォルダです。手元のデータベースで試した添付を、共有の環境で使う保存先（既定は `C:\Users\<名前>\creepy-code-uploads`）と分けるために指定しています。
  フォルダの名前は自由に変えられます。
- 起動が終わったら、ブラウザで <http://localhost:8080/auth/login> を開きます。
- 同じ PowerShell の画面で、もう一度アプリを起動するときは、環境変数の行は打ち直さなくても大丈夫です（画面を閉じたら、打ち直してください）。
- アプリを止めるときは、PowerShell の画面で `Ctrl` と `C` を同時に押します。

> 注意：`$env:` で設定した値は、その PowerShell の画面を閉じると消えます。
> 共有の Supabase の値を、同じ画面に設定したままにしないでください。

---

## 6. テスト用アカウント

下のアカウントでログインできます。パスワードは、2つの種類に分かれています。

- `planner2@example.com` と `customer2@example.com` は、手元専用のテストデータのために新しく作ったアカウントです。パスワードは「Password1」です。
- 残りの3人（`customer@example.com`・`planner@example.com`・`admin@example.com`）のパスワードは、`db/03_insert_testdata.sql` に書いてあるとおりです。

| メールアドレス | パスワード | 種類 | 何を確かめられるか |
| --- | --- | --- | --- |
| `customer@example.com` | `db/03_insert_testdata.sql` に書いてあるとおり | お客様 | 担当プランナーが決まったプランがあります。チャット（お客様の画面）で、メッセージや添付のやり取りを確かめられます。担当プランナーは `planner@example.com` です。 |
| `planner@example.com` | `db/03_insert_testdata.sql` に書いてあるとおり | プランナー | `customer@example.com` の担当です。担当プランのチャットで、お客様とのやり取りを確かめられます。 |
| `planner2@example.com` | `Password1` | プランナー | 担当していないプランナーです。`customer@example.com` のプランを開こうとすると、見られないこと（404 の表示）を確かめられます。 |
| `customer2@example.com` | `Password1` | お客様 | 担当がまだ決まっていないプランがあります。チャットに「担当がまだ」と出ること、メッセージを送れないことを確かめられます。 |
| `admin@example.com` | `db/03_insert_testdata.sql` に書いてあるとおり | 管理者 | 管理者の画面（ダッシュボードなど）を確かめられます。 |

- お客様は、自分の一番新しいプランのチャットだけを見られます。
- プランナーは、自分が担当しているプランのチャットだけを見られます。
- `planner2@example.com` で、担当外のプランを開く例：<http://localhost:8080/planner/plans/1/chat>
  （最初の起動なら、`customer@example.com` のプランは 1 番です。番号が違うときは、`planner@example.com` で開いた担当プラン一覧のリンクで確かめてください。）

> 注意：`db/03_insert_testdata.sql` のパスワードは、共有の Supabase にも同じものが入っています。
> 一方、この Docker の中の接続のパスワード（`creepy_local_only`）は、手元専用で共有のものではありません。
> 共有の Supabase のパスワードは、ここに書かないでください。

---

## 7. アプリ用のユーザー（`creepy_app`）で試す（任意）

共有の Supabase では、アプリは表の読み書きだけに絞った `creepy_app` でつなぎます。
同じ権限を、手元の Docker で試す手順です。

> **大事な注意**
> - この手順のパスワード（`creepy_app_local_only`）は **手元専用** です。共有の Supabase のパスワードではありません。
> - `db/08_create_app_roles.sql` は **共有の Supabase には流さないでください。** 共有の Supabase に流すのは、リーダーが行う別の作業です。
> - この節の作業は、手元の Docker の中だけで行います。

### 7-1. ユーザーを作る（起動している状態で、1回。2回流しても大丈夫）

PowerShell で、リポジトリのフォルダ（`CreepyCode`）の一番上から、次のように打ちます。
`db/08_create_app_roles.sql` を、表の持ち主 `creepy_local` として流します。

ファイルを一度コンテナの中に写してから流します。PowerShell 5.1 では、パイプでつなぐと日本語のコメントが `?` に化けたり、改行が抜けて一部の文が壊れたりするためです。

```powershell
docker cp db/08_create_app_roles.sql creepy-local-db-db-1:/tmp/08_create_app_roles.sql
docker exec -i creepy-local-db-db-1 psql -U creepy_local -d creepy_local -v ON_ERROR_STOP=1 -f /tmp/08_create_app_roles.sql
```

- `ERROR` が出なければ成功です。エラーで止まったときは、表示された内容を確かめてから、もう一度流してください。
- 2回流しても大丈夫です。

### 7-2. 手元専用のパスワードを決める

```powershell
docker exec -i creepy-local-db-db-1 psql -U creepy_local -d creepy_local -c "ALTER ROLE creepy_app WITH PASSWORD 'creepy_app_local_only';"
```

### 7-3. `creepy_app` で起動する

5 の手順と同じく、**1行ずつ** 打ちます。`DB_USERNAME` と `DB_PASSWORD` の2行が、5 とは違います。

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5433/creepy_local"
$env:DB_USERNAME = "creepy_app"
$env:DB_PASSWORD = "creepy_app_local_only"
$env:APP_STORAGE_DIR = "$HOME\creepy-code-uploads-local"
cd bridal-app
.\mvnw.cmd spring-boot:run
```

- 起動できて、<http://localhost:8080/auth/login> からテスト用アカウントでログインできれば、`creepy_app` の権限で動いています。
- 元の `creepy_local` に戻すには、PowerShell の画面を閉じて、5 の手順で開き直します。
