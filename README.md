# 設計レビュー指摘管理アプリ

[![テスト](https://github.com/taisei-yamashita-bz/review-tracker/actions/workflows/test.yml/badge.svg?branch=main)](https://github.com/taisei-yamashita-bz/review-tracker/actions/workflows/test.yml?query=branch%3Amain)

設計書のレビューで出た指摘を、登録から対応、確認、完了まで追うWebアプリです。担当者と期限を必ず決め、「誰が、いつ、何を判断したか」を履歴に残します。

**見どころ**

- [自分で直した指摘を、自分で「完了」にできない](#状態と権限のルールを1か所にまとめる)：状態と権限のルールを1か所にまとめています
- [2人が同時に操作しても、先の変更が気づかないうちに消えない](#同時更新で先の変更を消さない)：更新番号で競合を見つけます
- [画面を通さずに送信しても、権限のない操作はできない](#サーバー側で権限を確かめる)：サーバー側で毎回確かめます
- [指摘が増えても、一覧を表示するSQLの回数が増えない](#n1を避けて一覧を取得する)：必要な情報を1回のSQLで取得します

**技術**：Java 25 / Spring Boot 4.1 / Spring Security / Thymeleaf / MyBatis / MySQL 8.4 / GitHub Actions

## 作った理由

品質保証の業務で設計書を確認する中で、手戻りの多くは設計段階のあいまいさから生まれると感じました。
指摘を担当者の注意だけに頼ると、放置されたり、確認されないまま終わったりするおそれがあります。
それを仕組みで防ぐために、指摘を確認する側の経験から「誰が、いつ、何を判断したか」を追えることを重視し、要件を考えました。

実装では業務システムの開発を想定し、JavaとSpring Bootを選びました。
複数人が使い、データが増えていくことを前提に、次の点を考えて作っています。

- 同時更新：2人が同じ指摘を操作しても、先の変更が気づかないうちに上書きされない
- N+1問題：指摘の件数が増えても、一覧を表示するSQLの回数が増えない
- 権限：画面のボタンを隠すだけでなく、サーバー側でも操作できる人を確かめる

アプリに登録しているデータは、すべて架空のものです。

## 画面

### 指摘一覧

未完了の指摘を期限の近い順に並べ、期限切れを色と文字で示します。状態、担当者、重要度で絞り込めます。

![指摘一覧。期限切れの4件が赤い背景で先頭に並んでいる](docs/images/list.png)

### 指摘詳細

差し戻しと再対応を含め、誰が、いつ、何をしたかが変更履歴に残ります。

![指摘詳細。登録から差し戻し、再対応、承認までの履歴が新しい順に並んでいる](docs/images/detail.png)

### 競合したとき

承認者Bが差し戻しの理由を書いている間に、承認者Aが承認した例です。承認者Bの操作は反映されず、最新の内容が表示されます。入力した文章は消えません。

![競合の案内と、入力した文章が残った指摘詳細](docs/images/conflict.png)

## 見どころ

### 状態と権限のルールを1か所にまとめる

指摘は「未対応 → 対応中 → 確認待ち → 完了」と進み、確認待ちからは差し戻しもできます。承認と差し戻しができるのは、その指摘の担当ではない承認者だけです。

画面に出すボタンとサーバー側の判定でルールを別々に書くと、片方だけを直してずれるおそれがあります。そこで、着手、確認依頼、差し戻し、承認の「前の状態、後の状態、操作できる人、必須の入力」を `FindingAction` に1行ずつ書き、ボタンの表示と判定の両方で使っています。

- コード：[FindingAction.java](src/main/java/com/example/reviewtracker/service/FindingAction.java)、[FindingService.java](src/main/java/com/example/reviewtracker/service/FindingService.java) の `findDetail`（ボタン）と `changeStatus`（判定）
- 設計書：[状態と権限](docs/02_状態と権限.md)
- テスト：[FindingStatusTest.java](src/test/java/com/example/reviewtracker/FindingStatusTest.java)。4つの操作を4つの状態で試し、16通りのうち4通りだけが成功することを確かめます

### 同時更新で先の変更を消さない

指摘ごとに更新番号（`version`）を持たせ、画面を開いたときの番号と一致する場合だけ更新します（楽観的ロック）。

```sql
UPDATE findings SET status = ?, version = version + 1 WHERE id = ? AND version = ?
```

更新件数が0件なら、先に別の更新があったと判断し、競合として画面に伝えます。状態の更新と履歴の追加は同じトランザクションで行い、片方だけが残らないようにしています。

- コード：[FindingMapper.java](src/main/java/com/example/reviewtracker/mapper/FindingMapper.java) の `updateStatus`、[FindingService.java](src/main/java/com/example/reviewtracker/service/FindingService.java) の `changeStatus`
- 設計書：[データベース設計](docs/04_データベース設計.md#設計の判断)
- テスト：[FindingStatusTransactionTest.java](src/test/java/com/example/reviewtracker/FindingStatusTransactionTest.java)。2つの更新を同時に実行し、成功が1つ、増える履歴も1行だけであることを確かめます

### サーバー側で権限を確かめる

ボタンを隠すだけでは、URLへ直接送信する操作を防げません。登録と状態の変更では、サービスが毎回権限を確かめ、権限がなければ403を返します。操作した人のIDは、画面から受け取らずログイン情報から取ります。

- コード：[FindingService.java](src/main/java/com/example/reviewtracker/service/FindingService.java) の `checkCanCreate` と `changeStatus`、[FindingDetailController.java](src/main/java/com/example/reviewtracker/controller/FindingDetailController.java)
- 設計書：[状態と権限の「判定の順番」](docs/02_状態と権限.md#判定の順番)
- テスト：[FindingCreateTest.java](src/test/java/com/example/reviewtracker/FindingCreateTest.java)、[FindingStatusTest.java](src/test/java/com/example/reviewtracker/FindingStatusTest.java)。権限のない人の直接送信が403になることを確かめます

### N+1を避けて一覧を取得する

一覧には、指摘のほかに設計書名と担当者名も表示します。指摘ごとに設計書と担当者を取りに行くと、件数に応じてSQLが増えます（N+1問題）。そこで、3つのテーブルを結合し、1ページ分を1回のSQLで取得しています。

一覧の表示で実行するSQLは、件数、1ページ分の指摘、担当者の選択肢の3回です。SQLのログで、表示する指摘が20件のときも0件のときも3回であることを確かめました。回数を確かめる自動テストは、まだありません。

- コード：[FindingMapper.java](src/main/java/com/example/reviewtracker/mapper/FindingMapper.java) の `findPage`
- 設計書：[データベース設計](docs/04_データベース設計.md)、[画面設計の「指摘一覧」](docs/03_画面設計.md#指摘一覧)

## 使用技術と選んだ理由

| 技術 | 選んだ理由 |
| --- | --- |
| Java 25 | 長期サポート版で、Spring Boot 4.1の対応範囲に入るため |
| Spring Boot 4.1 | MyBatis Spring Boot Starterが対応している中で、最も新しいため（2026年12月25日時点） |
| Spring Security | 認証、パスワードのハッシュ化、CSRF対策を自作せずに済むため |
| Thymeleaf | 画面が4つと少なく、1つのアプリで完結するため |
| MyBatis | SQLを自分で書き、絞り込みや更新の条件を明確にできるため |
| MySQL 8.4 | 長期サポート版で、教材アプリの開発で使った経験があるため |

選ばなかった技術とその理由は、[技術選定](docs/06_技術選定.md)にあります。

## 動かし方

Windowsの手順です。コマンドはPowerShellで実行します。macOSとLinuxでは、違うところだけを添えています。

### 1. 必要なソフトを入れる

Git、Docker Desktop、JDK 25を使います。Gradleは、リポジトリにあるGradle Wrapperが自動で取得します。

```powershell
winget install --id Git.Git -e
winget install --id Docker.DockerDesktop -e
winget install --id EclipseAdoptium.Temurin.25.JDK -e
```

macOSとLinuxでは、[Git](https://git-scm.com/downloads)、[Docker](https://docs.docker.com/get-started/get-docker/)、[Temurin 25](https://adoptium.net/temurin/releases/?version=25)の公式サイトから入れてください。

インストール後にPCの再起動を求められたら、再起動します。Docker Desktopを起動し、PowerShellを開き直して、次のコマンドがすべてエラーなく終わることを確かめます。

```powershell
git --version
docker info
java -version
```

### 2. ソースコードを取得する

```powershell
git clone https://github.com/taisei-yamashita-bz/review-tracker.git
cd review-tracker
```

以降のコマンドは、すべてこのフォルダーで実行します。

### 3. パスワードを決める

```powershell
Copy-Item .env.example .env
notepad .env
```

macOSとLinuxでは `cp .env.example .env` を実行し、テキストエディターで開きます。

空欄の3つに、自分で決めた値を半角英数字で入れて保存します。ほかの値は変えません。`.env` はGitの管理から外しています。

| 変数 | 使いみち |
| --- | --- |
| `MYSQL_ROOT_PASSWORD` | MySQLの管理者のパスワード |
| `DB_PASSWORD` | アプリがMySQLに接続するときのパスワード |
| `DEMO_PASSWORD` | デモ用の利用者5人に共通の、ログインのパスワード（72文字以内） |

### 4. MySQLを起動する

```powershell
docker compose up -d --wait
```

初回はMySQLのイメージを取得し、テーブルを作ります。準備ができるとコマンドが終わります。

### 5. アプリを起動する

```powershell
.\gradlew.bat bootRun --args='--spring.profiles.active=demo'
```

macOSとLinuxでは、`.\gradlew.bat` を `./gradlew` に置き換えます。

`Started ReviewTrackerApplication` と表示されたら、<http://localhost:8080/login> を開きます。アプリが動いている間、このコマンドは終わりません。

初回の起動時に、架空の利用者5人、設計書3件、指摘25件を登録します。

### 6. ログインする

パスワードは5人とも、`.env` の `DEMO_PASSWORD` に入れた値です。

| 氏名 | メールアドレス | 役割 | できること |
| --- | --- | --- | --- |
| 指摘者A | `reviewer-a@example.com` | 指摘者 | 指摘の登録 |
| 担当者A | `developer-a@example.com` | 担当者 | 自分が担当する指摘の着手、確認依頼 |
| 担当者B | `developer-b@example.com` | 担当者 | 同上 |
| 承認者A | `approver-a@example.com` | 承認者 | 自分が担当していない指摘の承認、差し戻し。自分が担当する指摘の着手、確認依頼 |
| 承認者B | `approver-b@example.com` | 承認者 | 同上 |

指摘の閲覧は、全員ができます。ひととおり試すには、次の順に操作します。

1. 指摘者Aでログインし、担当を「担当者A」にして指摘を登録する
2. 担当者Aでログインし直し、その指摘を着手して、対応内容を書いて確認依頼する
3. 承認者Aでログインし直し、承認するか、理由を書いて差し戻す

### 7. 止める、作り直す

アプリは、起動したPowerShellで `Ctrl + C` を押して止めます。MySQLは次のコマンドで止めます。データは残ります。

```powershell
docker compose stop
```

データを最初の状態に戻すときは、次のコマンドで**データをすべて消し**、手順4からやり直します。`.env` のパスワードを変えたときも、作り直しが必要です。

```powershell
docker compose down -v
```

MySQLは3307番、アプリは8080番のポートを使います。起動時にポートが使用中というエラーが出たら、そのポートを使っているほかのソフトを止めてください。

## テスト

手順4でMySQLを起動した状態で実行します。

```powershell
.\gradlew.bat test
```

正しく動くことに加えて、「できてはいけない操作ができないこと」を重点的に確かめています。テストには本番の想定と同じMySQLを使います。2026年12月26日の時点で132件あります。

| 確かめること | テスト |
| --- | --- |
| 状態と操作の16通りのうち、4通りだけが成功する | [FindingStatusTest](src/test/java/com/example/reviewtracker/FindingStatusTest.java) |
| 同時に更新しても、成功するのは1つだけになる | [FindingStatusTransactionTest](src/test/java/com/example/reviewtracker/FindingStatusTransactionTest.java) |
| 履歴の追加に失敗したら、状態の更新も指摘の登録も取り消される | [FindingStatusTransactionTest](src/test/java/com/example/reviewtracker/FindingStatusTransactionTest.java)、[FindingCreateRollbackTest](src/test/java/com/example/reviewtracker/FindingCreateRollbackTest.java) |
| 指摘者以外は、登録画面を開くことも直接送信することもできない | [FindingCreateTest](src/test/java/com/example/reviewtracker/FindingCreateTest.java) |

Pull Requestの作成・更新時と、mainへのpush時に、GitHub Actionsですべてのテストを自動実行します（[設定](.github/workflows/test.yml)）。観点の一覧は[テスト方針](docs/05_テスト方針.md)にあります。

## 自分とAIの分担

- 自分：題材と要件の決定、AIの提案を採用するかの判断、画面での動作確認、プルリクエストの作成とマージ
- AI：設計書・コード・テストの下書き、計画と画面のレビューでの助言

AIにはClaude Codeを使い、守らせるルールを[CLAUDE.md](CLAUDE.md)に書いています。

### 開発中に直した点

| 直した点 | 前 | 後 | 理由 |
| --- | --- | --- | --- |
| 一覧の並び順 | 期限の近い順 | 未完了を先、完了を後にし、それぞれ期限の近い順 | 期限の順だけだと、完了した古い指摘が先頭に並び続け、対応が必要な指摘が埋もれるため |
| 競合したときの文言 | 「ほかの人が更新しました」 | 「画面を開いた後に、この指摘が更新されました」 | 更新番号の違いで分かるのは更新があったことだけで、誰が更新したかは分からないため |
| MySQLの準備完了の判定 | `localhost` で確かめる | `127.0.0.1` で確かめる | `localhost` だと、テーブルを作っている途中の一時サーバーにもつながり、準備完了と誤って判定されるため |

## 第1版の制約

- **登録ボタンをすばやく2回押すと、同じ指摘が2件登録されることがあります。** 第1版には削除の機能がないため、重複した指摘は消せません。少人数での利用を想定しており、重複してもデータは壊れないため、対応を見送りました。対応するなら、送信ごとに使い捨ての番号を持たせ、同じ番号の送信を1回だけ受け付けます
- 利用者と設計書の登録画面はありません。初期データで用意します
- 登録した指摘の内容、担当者、期限の変更と、指摘の削除はできません
- メール通知、ファイル添付、コメント、CSV出力、集計はありません

詳しくは[要件定義](docs/01_要件定義.md)にあります。
