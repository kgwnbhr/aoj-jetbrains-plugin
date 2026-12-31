# Architecture & Development Plan

## 1. コンセプト

JetBrains IDE（GoLand を主対象としつつ IntelliJ Platform 共通）上で、AOJ の **既存コース学習** と **プログラミングコンテスト参加** をシームレスに行えるプラグインを構築する。

### 基本原則

1. **IDE 非依存コア**: `plugin.xml` の必須依存は `com.intellij.modules.platform` のみに留める。言語固有の IDE API には直接依存せず、外部コマンド（`go run` / `go build` 等）および設定可能な言語プロファイルを通じて実行・テストを行う。
2. **Go 言語ファースト**: デフォルト言語プロファイルを `Go` とし、AOJ の提出言語名 `"Go"`・標準的な競技プログラミング用 `main.go` テンプレート（`bufio.NewReader` / `bufio.NewWriter` 等）を標準装備する。
3. **非同期・ノンブロッキング UI**: ネットワーク通信・ローカル実行・ジャッジポーリングはすべてバックグラウンドスレッド（Kotlin Coroutines / IntelliJ `Backgroundable`）で実行し、IDE の EDT をブロックしない。
4. **セキュアな認証情報管理**: AOJ のログイン資格情報（ID / パスワード）は `com.intellij.credentialStore.PasswordSafe` に保存し、プロジェクト設定ファイルに平文保存・ログ出力しない。
5. **AOJ 利用規約・AOJ Developers ガイドラインの遵守**:
   - **無料・非商用**: 登録コードの商用利用禁止規約に従い、教育・学習支援目的の非商用プラグインとする。
   - **サーバー負荷配慮**: API 呼び出しは同時実行数を制限（最大 2 並列）し、コース・問題一覧・問題文はローカルキャッシュを活用する。全問題のテストケース一括プリフェッチは行わない。
   - **提出制御**: 提出は必ずユーザーの明示的な操作をトリガーにし、二重送信防止ガードと段階的ポーリング（上限回数あり）を実装する。自動テスト・CI から本番 AOJ への提出は絶対に行わない。
   - **コンテンツ非同梱**: 問題文・画像・テストケースはプラグインバイナリ・リポジトリに同梱せず、オンデマンド取得し、キャッシュはユーザーのソースリポジトリ外（IDE キャッシュ等）に分離する。

---

## 2. AOJ API 整理

AOJ は公式の REST / Resource / Data API を提供している（2026/09/07 付で Main API は `https://judgeapi.u-aizu.ac.jp/` から `https://onlinejudge.u-aizu.ac.jp/api/` へ移行済み）。

- **Main API Base**: `https://onlinejudge.u-aizu.ac.jp/api`
- **Resource API Base**: `https://onlinejudge.u-aizu.ac.jp/resources`
- **Testcase Data Base**: `https://judgedat.u-aizu.ac.jp`

| 用途 | エンドポイント例 | 備考 |
|---|---|---|
| ログイン（セッション作成） | `POST /session` | JSON `{ "id", "password" }`、Cookie (`JSESSIONID`) を保持 |
| セッション確認 / ログアウト | `GET /self`, `DELETE /session` | ログイン状態の確認と破棄 |
| コース一覧取得 | `GET /resources/divisions/courses` | ITP1, ALDS1, DSL 等 |
| コース詳細 / トピック | `GET /resources/divisions/courses/{courseId}` | コース内のトピック構成 |
| 問題一覧（検索・カテゴリ） | `GET /problems/courses/{courseId}`, `GET /problems/challenges/...` | 問題メタデータ・制限時間・メモリ |
| 問題文取得 | `GET /resources/descriptions/{lang}/{problemId}` | `ja` / `en` の HTML 問題文 |
| サンプルテストケース取得 | `GET https://judgedat.u-aizu.ac.jp/testcases/samples/{problemId}` | 空の場合は問題文 HTML からフォールバック抽出 |
| 解答提出 | `POST /submissions` | JSON `{ "problemId", "language": "Go", "sourceCode" }` |
| 提出結果・履歴取得 | `GET /submission_records/recent`, `GET /submission_records/users/{userId}` | トークン突合・Verdict ポーリング |
| コンテスト（Arena） | `GET /arenas`, `GET /arenas/{arenaId}/problems` 等 | コンテスト参加時の問題取得・提出対応 |

> **Note**: 実装着手のフェーズで実際のレスポンス JSON スキーマを検証し、テスト用フィクスチャとして固定化する。

---

## 3. パッケージ構成案

```text
com.github.kgwnbhr.aoj
├── AojBundle.kt                  # メッセージリソースバンドル
├── api/                          # AOJ HTTP クライアント・Cookie 管理・DTO
│   ├── AojApiClient.kt
│   └── model/
├── auth/                         # ログイン状態管理・PasswordSafe 連携
│   └── AojAuthService.kt
├── language/                     # 言語プロファイル（Go デフォルト + 拡張可能）
│   ├── LanguageProfile.kt
│   └── GoLanguageProfile.kt
├── runner/                       # サンプル取得・ローカル実行・Diff 判定
│   ├── SampleTestService.kt
│   └── LocalTestRunner.kt
├── workspace/                    # 問題ディレクトリ・テンプレート生成・ファイル紐付け
│   └── ProblemWorkspaceService.kt
├── settings/                     # プラグイン設定（言語、作業ディレクトリ、テンプレート等）
│   ├── AojSettingsState.kt
│   └── AojSettingsConfigurable.kt
└── ui/                           # ToolWindow（コース/コンテストツリー、問題文、テスト、提出）
    ├── AojToolWindowFactory.kt
    ├── ProblemBrowserPanel.kt
    ├── ProblemViewerPanel.kt
    ├── TestRunnerPanel.kt
    └── SubmissionPanel.kt
```

---

## 4. 開発ロードマップ

### Phase 1: リポジトリ構築 & API クライアント基盤
- [x] IntelliJ Platform Plugin 2.x プロジェクト初期化
- [x] JDK 21 / Gradle Wrapper 環境整備とビルド・テスト通過確認
- [x] AOJ API クライアント実装（Courses / Challenges / Problems / Arenas / Descriptions / Samples / Auth / Submissions / Verdicts）とモックサーバー単体テスト

### Phase 2: コース・問題ブラウザ & 問題文ビューア
- [x] Tool Window に Courses / Challenges / Arena / Search ブラウザ実装
- [x] JCEF（およびフォールバック）によるライト/ダークテーマ対応の問題文ビューア実装

### Phase 3: ワークスペース生成 & ローカルサンプルテスト実行
- [x] Go 言語テンプレート生成（カテゴリ別・Arena パス配置・`go.mod` 自動生成・問題 ID 自動検出）
- [x] サンプルテストケース取得（Data API + HTML フォールバック）
- [x] ローカル実行エンジン（コンパイル1回実行・タイムアウト強制終了・出力比較・Diff Viewer・カスタムケース対応）

### Phase 4: AOJ 認証・提出・ジャッジ結果 & 進捗管理
- [x] `PasswordSafe` を用いたログイン / セッション復元 / ログアウト管理
- [x] 二重送信ガード付きのコード提出と段階的 Verdict ポーリング＆テストケース詳細・履歴表示
- [x] AC 済みステータス表示・フィルタリング

### Phase 5: プロコン（Arena）支援 & マルチ言語拡張
- [x] Arena 一覧・Arena ID 直接読込・アリーナ問題提出対応
- [x] ユーザー設定画面（`Settings → Tools → AOJ Companion`）と Tools メニューアクション
- [x] Go 以外の言語プロファイル（C++23, Python 3, Rust, Java）プリセット追加
- [ ] 実機 GoLand でのユーザー動作確認フィードバック反映・JetBrains Marketplace 公開準備
