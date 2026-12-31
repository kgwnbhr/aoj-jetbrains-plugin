# AOJ Companion (`aoj-jetbrains-plugin`)

[Aizu Online Judge (AOJ)](https://onlinejudge.u-aizu.ac.jp/) の既存コース学習およびプログラミングコンテスト（Arena / Challenges）参加を、GoLand をはじめとする JetBrains IDE 上で完結させるための**非公式**プラグインです。

> **免責・利用方針**: 本プラグインは会津大学および Aizu Online Judge とは無関係の非公式サードパーティ製ツール（無料・非商用・学習支援目的）です。問題文・画像・テストケース等のコンテンツは本リポジトリおよびプラグインバイナリに一切同梱せず、ユーザー操作に応じて AOJ 公式 API からオンデマンドで取得します。

## 主な機能

1. **問題ブラウザ（`AOJ` Tool Window → `Browse` タブ）**
   - **Courses**: コース（ITP1, ALDS1, DSL 等）→ トピック → 問題のオンデマンドツリー表示、AC 進捗表示
   - **Challenges**: JOI / PCK / ICPC / JAG 等の大分類・中分類 → コンテスト / Day → 問題一覧
   - **Arena (Contests)**: 開催中・予定・終了済みアリーナ一覧および Arena ID 直接入力による問題取得
   - **Search / Volumes**: 問題 ID・タイトルキーワード検索および Volume 閲覧
   - ステータスフィルタ（All / Unsolved / Solved）
2. **問題文ビューア（`Problem` タブ）**
   - 日本語 / 英語切替（欠落時は自動フォールバック）
   - IDE のライト / ダークテーマに追従した HTML 表示（JCEF ベース、非対応環境は Swing HTML フォールバック）
   - 問題ページをブラウザで開くリンク、コード作成ショートカット
3. **テンプレート生成 & ローカルテスト実行（`Test` タブ）**
   - **Go 言語ファースト**（`main.go` テンプレート展開・`go.mod` 自動生成対応・1問1ディレクトリ配置で `package main` 重複を回避）
   - **マルチ言語プリセット**（Go / C++23 / Python 3 / Rust / Java）およびコマンド・テンプレートのカスタマイズ対応
   - サンプルテストケースの自動取得（Data API + 問題文 HTML フォールバック）とカスタムケース追加・編集
   - コンパイル1回＋全ケース実行、タイムアウト強制停止（TLE 判定）、AC / WA / TLE / RE / CE 判定
   - IntelliJ 標準の **Diff Viewer** による Expected vs Actual 比較
4. **AOJ アカウント連携 & 提出（`Submit` タブ）**
   - HTTPS セッション認証（`https://onlinejudge.u-aizu.ac.jp/api/`）＋ IntelliJ `PasswordSafe` による安全な資格情報保管
   - 提出前確認ダイアログ・二重送信防止ガード
   - 通常問題・Arena 問題の両方への提出と、ジャッジ結果（Verdict・CPU 時間・メモリ・ケース別結果・CE/RE 詳細）の段階的ポーリング表示
   - 選択中問題の自分の提出履歴表示
5. **設定 & クイックアクション**
   - **Settings → Tools → AOJ Companion** でデフォルト言語・作業ディレクトリ・カスタムコマンド・テンプレート・比較オプション（末尾空白無視、浮動小数点許容誤差）・追加 PATH を設定可能
   - **Tools → AOJ Companion** メニュー（キーマップ割当可能）から `Run AOJ Samples` / `Submit to AOJ` を直接実行

## プラグインのインストール方法（ZIP 配布）

1. `./gradlew buildPlugin`（または GitHub Actions / Releases）から生成された `aoj-jetbrains-plugin-<version>.zip` を取得します。
2. GoLand（または IntelliJ IDEA / CLion / RustRover / PyCharm 等の JetBrains IDE 2024.3 以降）を開きます。
3. **Settings (Preferences) → Plugins → ⚙️ → Install Plugin from Disk...** を選び、ZIP ファイルを指定します。
4. IDE を再起動すると、右側のサイドバーに **AOJ** ツールウィンドウが表示されます。

## 開発・ビルド手順

### 要件
- **JDK 21**
- （Go のローカルテスト実行を行う場合）Go ツールチェイン

### コマンド

```bash
# ユニットテスト実行（モックサーバー使用、本番 AOJ にはアクセスしません）
./gradlew test

# 配布用プラグイン ZIP 生成 (build/distributions/aoj-jetbrains-plugin-*.zip)
./gradlew buildPlugin

# IntelliJ IDEA Community サンドボックスで動作確認
./gradlew runIde

# ローカルの GoLand 上で直接動作確認（macOS 例）
./gradlew runIde -PlocalIdePath="/Applications/GoLand.app"
```

> macOS で Homebrew の `openjdk@21` を使う場合は、`JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home ./gradlew ...` のように指定してください。

## ドキュメント

- [アーキテクチャ設計・AOJ API 整理・規約準拠方針](docs/architecture.md)
- [変更履歴 (CHANGELOG)](CHANGELOG.md)

## 生成 AI の活用について (AI-Assisted Development)

本プラグインは、アーキテクチャ設計・実装・テストコード作成・ドキュメント整備を含む開発工程全般において、**生成 AI の多大な貢献によって完成しています**。
利用・コントリビュートの際は、上記の経緯をご理解のうえ、ご自身の環境での動作確認および必要に応じてソースコードのレビューを行ってご利用ください。

## 免責事項 (Disclaimer)

- **非公式・非商用ツール**: 本プラグインは会津大学および Aizu Online Judge (AOJ) とは無関係の非公式サードパーティ製ツールであり、無料・非商用の学習支援目的で公開しています。
- **無保証 (AS IS)**: 本ソフトウェアは「現状有姿（AS IS）」で提供され、明示または黙示を問わず、商品性、特定目的への適合性、権利非侵害を含むいかなる保証も行いません。
- **責任の制限**: 本プラグインの利用（ローカルでのコード実行、AOJ への解答提出、コンテスト参加、認証情報の管理等）に起因して生じたいかなる損害や不利益（誤提出、コンテスト上のペナルティ、ファイル破損・データ損失、アカウント制限等）についても、作者は一切の責任を負いません。ご自身の責任においてご利用ください。
- **外部サービス依存**: AOJ の仕様変更・メンテナンス・障害等により、本プラグインの一部または全機能が予告なく動作しなくなる場合があります。
- **規約・コンテンツの扱い**: 問題文・画像・テストケース等のコンテンツは本リポジトリおよびプラグインバイナリに同梱しておらず、ユーザー操作に応じて AOJ 公式 API からオンデマンドで取得します。利用にあたっては [AOJ 利用規約](https://onlinejudge.u-aizu.ac.jp/term_of_use) および参加コンテストのルールを遵守してください。
