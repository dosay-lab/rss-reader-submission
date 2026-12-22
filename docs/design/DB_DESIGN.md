# DB設計書｜よりみちの本棚（提出用・現行実装）

- 版：提出用 v1.0／2026-12-22
- 対象：公開提出リポジトリの現行Java/H2実装
- 文書区分：管理repoの承認済み論理データモデル v0.4／物理DB候補 v0.2（D-040/041/045）を参照した**実装DBの説明**。旧候補の13表を、今回6表などへ正式変更したという承認ではない。
- 図・DDLの参照：`src/main/resources/schema.sql`、`exploration-schema.sql`、`SubmissionStore.java`、`LiveMetadataStore.java` 等。リポジトリ内の現物コードと当文書が異なる場合は現物を優先して差分を報告する。

## 1. 保存領域と責務

| 領域 | 用途 | 主なテーブル | ソース |
|---|---|---|---|
| `submission-data/books.mv.db` | 自作RSS108記事の固定データ／内容一致の検証 | `submission_meta`, `self_article` | `SubmissionStore.java` |
| `live-data/live.mv.db` | 公式RSSの適格メタデータと提供元別取得状態 | `live_meta`, `live_article`, `live_status` | `LiveMetadataStore.java` |
| 旧/代替の候補経路（本提出起動の主経路ではない） | 旧固定XML試験・分離実RSS/管理審査の履歴保存 | `feed_source`, `article`, `fetch_run`, `genre`, `article_genre`, `genre_relation` ほか | `schema.sql`, `exploration-schema.sql`, `real-storage-schema.sql` 等 |

**重要：** 2つの現行DBと旧候補DBは別の保存スキーマであり、一つの「6表DB」で稼働する説明に混同しない。自作記事と公式RSSの記事は出典・原文・権利条件も分離する。

## 2. 現行自作データDB

`submission-data/` は別フォルダを前提とする。初回initで新しいDBを作成し、import-selfが同梱3フィード計108記事を照合して登録する。

| 表 | 主キー/制約 | 主な列と意味 |
|---|---|---|
| `submission_meta` | 固定marker文字列 | `SUBMISSION_SELF_V1`、DB取り違え防止 |
| `self_article` | `article_id BIGINT PK`, `guid UNIQUE`, `original_url UNIQUE` | `source_id`, `title`, `body`, `genre_id`, `published_at`。自作本文を保持するが実RSS本文は保存しない。 |

`SubmissionContent.java` が `submission-feeds/SELF-01〜03.xml` と `manifest.tsv` の内容・ハッシュ・記事ID/GUID/原文を検証する。既存DBが固定コーパスと不一致なら拒否、無断修復・重複挿入をしない。自作記事の原文は同一オリジンの `/self-original/{id}`。

## 3. 現行公式RSSメタデータDB

`live-data/` は公式RSS用の独立したH2ファイルDBであり、外部RSS原本XML・個別審査票を配布DBとして保存しない。

| 表 | 主キー/索引 | 主な列 |
|---|---|---|
| `live_meta` | 固定マーカーを照合 | `marker = D066_LIVE_METADATA_V1`。対応バージョン確認 |
| `live_article` | `article_id BIGINT IDENTITY PK`, `UNIQUE(source_id,external_sha)` | `source_id`, `external_sha`（ID照合ハッシュ）, `title`, `original_url`, `published_at` nullable, `genre_id`, `added_at`, `policy_version` |
| `live_status` | `source_id PK` | `outcome`, `last_attempt`, `last_success`, `accepted`, `held` |

- 提供元IDはSRC-01/02/03に固定、適格HTTPS原文・各公式ホストと利用条件を再確認した場合のみ保存対象となる。
- `external_sha` は提供元IDと項目識別情報を結合してSHA-256で作成。同一識別子の既存記事では原文URL一致を要求し、題名・日時だけを更新する。識別・URL不一致は安全側で停止。
- 提供元別に最新300記事までの上限を設定し、総数は最大900。自作108を合わせた探索モデルの上限は1,008件。
- 取得成功時には記事保存と `live_status` の状態更新を扱い、提供元別の失敗時には原則として既存の確認済み記事を保持する。
- 保存の判定に使う `policy_version` は `D066_OFFICIAL_RSS_METADATA_ONLY_V1`。保存済み行でも表示時に現行権利・原文条件の再確認が必要。第三者権利をこの文字列だけで認定しない。
- 外部取得・DB更新は閲覧HTTPリクエストの中で実行せず、起動/更新用ローカルCLIと分離する。

## 4. 旧LEVEL02設計候補の6表との関係

旧 `schema.sql` と `exploration-schema.sql` には次の6表がある。

| 表 | 関係 |
|---|---|
| `feed_source` | `source_id` で固定情報源の許可・取得状態を管理 |
| `article` | `article_id` と `source_id`、外部ID/原文URL、登録・更新日時、提供フラグ |
| `fetch_run` | `run_id`、取得結果と登録/更新/不変件数・エラー |
| `genre` | `genre_id`、名称、選択可否 |
| `article_genre` | (`article_id`, `genre_id`) 複合PK・外部キー、分類根拠 |
| `genre_relation` | (`origin_genre_id`, `target_genre_id`) 複合PK・自己関係禁止 |

この6表は自作LEVEL02候補で使った旧データモデルを説明するためのもので、**今回の公開版を動かすためにこの6表が全て同一DBに必要という意味ではない**。正式P1/02設計の旧候補13表（9+4）とも区別する。

## 5. ER関係の概念図

```mermaid
flowchart LR
  subgraph 自作固定
    SM[submission_meta]
    SA[self_article]
  end
  subgraph 公式RSSメタデータ
    LM[live_meta]
    LA[live_article]
    LS[live_status]
  end
  SRC[固定提供元ID SRC-01〜03] -->|source_id| LA
  SRC -->|source_id PK| LS
  LM -.->|schema marker| LA
  SM -.->|schema marker| SA
  C[ブラウザ内購読・興味] -.->|絞込/閲覧状態・DB書込なし| VIEW[読取API]
  SA --> VIEW
  LA --> VIEW
  LS --> VIEW
```

上図の点線は概念上の参照であり、SQL外部キーを意味しない。現行自作/公式DBには両者を結ぶDB間外部キーは存在せず、アプリ側の固定カタログとジャンル関連ルールで一覧を合成する。ジャンル9件・直接関連先は `IntegratedExploration.java` と `IntegratedExplorationModel.java` のローカルモデルで管理し、利用者ごとの購読・興味はH2ではなくブラウザlocalStorageに保持する。

## 6. 整合性、性能、障害

- H2ファイルの実体とロックはアプリの作業ディレクトリに生成。無断で別バージョンの既存DBへ上書き取込をしない。
- 閲覧APIはローカルループバック `127.0.0.1:18085` 上でGET4経路。公開管理HTTP書込・会員DB・複数端末同期は実装対象外。
- 正常な停止は対話コンソールの `STOP`。再起動後は同じDBの保存記事を読み戻す。独立レビュー用の保存XMLや私有審査データは同梱不要。
- 2026-12-22：自作108＋合成公式900件のH2保存・閉鎖・再開とJava API、合成1008件HTTP p95測定を実測。公式ネット取得ではSRC-01が22採用/12保留、SRC-02が0採用/22保留、SRC-03が20採用/0保留、合計公式42件＋自作108件を報告。
- ただし正式な10情報源×100件という構成、同時更新・タイムアウト・バックアップ/復元等を含む全運用受入は**未完了**。現行の公式XML件数は取得時点によって変わる。

## 7. 再現と関連資料

- 起動・確認：[README.md](../../README.md)
- 機能：[FUNCTIONAL_SPEC.md](FUNCTIONAL_SPEC.md)
- 測定・未実施：[TEST-REPORT.md](../TEST-REPORT.md)
- 出典・提供停止条件：[EXTERNAL-DATA.md](../EXTERNAL-DATA.md)

**実装コードと試験履歴は変更していない。** 本文は公開版を説明する提出用の設計追補であり、D-034全項目の製品受入や正式技術の無条件承認を宣言しない。
