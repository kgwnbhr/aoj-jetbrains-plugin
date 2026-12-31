# AOJ Companion (`aoj-jetbrains-plugin`)

[Aizu Online Judge (AOJ)](https://onlinejudge.u-aizu.ac.jp/) の既存コース学習およびプログラミングコンテスト（Arena / Challenges）参加を、GoLand をはじめとする JetBrains IDE 上で完結させるための**非公式**プラグインです。

> **免責・利用方針**: 本プラグインは会津大学および Aizu Online Judge とは無関係の非公式サードパーティ製ツール（無料・非商用・学習支援目的）です。問題文・画像・テストケース等のコンテンツは本リポジトリおよびプラグインバイナリに一切同梱せず、ユーザー操作に応じて AOJ 公式 API からオンデマンドで取得します。

## 主な機能

ブラウザと IDE を行き来せずに、問題の探索からローカルテスト、提出・結果確認までを JetBrains IDE の中で完結できます。

### 1. 問題を探す（`Browse` タブ）
- **コース学習（Courses）**: ITP1 や ALDS1 などの学習コースをトピックごとに一覧できます。
- **過去問・コンテスト（Challenges / Arena）**: JOI・PCK・ICPC などの過去問や、開催中・予定のコンテスト（Arena ID の直接指定にも対応）から問題を開けます。
- **検索と絞り込み**: 問題 ID・タイトル検索や Volume 閲覧に対応し、AC 済みマークの表示や「未解答のみ」の絞り込みができます。

### 2. 問題文を読む（`Problem` タブ）
- 日本語・英語を切り替えて問題文を表示できます（片方の言語が無い場合は自動で他方を表示）。
- IDE のライト／ダークテーマに合わせて見やすく表示され、元の AOJ 問題ページもワンクリックでブラウザから開けます。

### 3. コードを書いて手元でテストする（`Test` タブ）
- 問題を選ぶだけで、解答用のフォルダとテンプレートコードを自動生成します（初期設定は **Go**。C++23・Python 3・Rust・Java にも対応）。
- サンプル入出力を自動で読み込み、手元で一括テスト（AC / WA / TLE / RE / CE の判定）ができます。
- 期待出力と異なる場合は IDE 標準の差分ビュー（Diff）で並べて比較でき、独自のテストケースも自由に追加・編集できます。

### 4. そのまま提出して結果を確認する（`Submit` タブ）
- AOJ アカウントでログインすると、開いているコードを IDE から直接提出できます（パスワードは IDE の安全な資格情報ストレージに保管）。
- 提出前の確認ダイアログで誤提出を防ぎつつ、ジャッジ結果・実行時間・メモリ・エラー詳細・自分の過去の提出履歴をそのまま確認できます。

### 5. 好みに合わせてカスタマイズ
- **Settings → Tools → AOJ Companion** で、使用言語・テンプレート・ファイル保存先・ビルド／実行コマンド・出力比較ルール（末尾空白や小数誤差）を自由に変更できます。
- **Tools → AOJ Companion** メニューから、ローカルテストや提出にキーボードショートカットを割り当てることもできます。

## スクリーンショット

※いずれもデモ用データを用いて実際のプラグイン UI を描画した画面です。

| Browse（コース・問題ブラウザ） | Problem（問題文ビューア） |
|---|---|
| ![Browse tab](docs/images/01-browse.png) | ![Problem tab](docs/images/02-problem.png) |

| Test（サンプル実行・結果確認） | Submit（提出・ジャッジ結果・履歴） |
|---|---|
| ![Test tab](docs/images/03-test.png) | ![Submit tab](docs/images/04-submit.png) |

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
