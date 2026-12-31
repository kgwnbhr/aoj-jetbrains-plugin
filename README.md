# AOJ for JetBrains (`aoj-jetbrains-plugin`)

[Aizu Online Judge (AOJ)](https://onlinejudge.u-aizu.ac.jp/) の既存コース学習およびプログラミングコンテスト参加を、GoLand をはじめとする JetBrains IDE 上で完結させるための**非公式** IntelliJ Platform プラグインです。

> **免責・利用方針**: 本プラグインは会津大学および Aizu Online Judge とは無関係の非公式サードパーティ製ツール（無料・非商用・学習支援目的）です。問題文・画像・テストケース等のコンテンツは本リポジトリおよびプラグインバイナリに一切同梱せず、ユーザー操作に応じて AOJ 公式 API からオンデマンドで取得します。

## 設計方針

- **マルチ JetBrains IDE 対応**: `com.intellij.modules.platform` のみを必須依存とすることで、GoLand だけでなく IntelliJ IDEA / CLion / RustRover / PyCharm など幅広い JetBrains IDE で動作します。
- **Go 言語ファースト & マルチ言語拡張可能**: 初期リリースでは Go 言語でのテンプレート生成・ローカルテスト実行・AOJ 提出を第一級サポートしつつ、言語プロファイル設定によって他言語（C++, Python, Rust, Java 等）にも対応できる構造にします。
- **学習とコンテストの両立**: Courses（ITP1, ALDS1, DSL 等）の体系的な学習と、Challenges / コンテスト（Arena 等）での素早い問題取得・検証・提出の両方をサポートします。

## 想定している主な機能

1. **問題ブラウザ（Tool Window）**
   - コース一覧（Courses）→ トピック → 問題のツリー表示
   - 問題 ID / カテゴリ（Challenges / Volumes）検索、コンテスト（Arena）問題の取得
   - AC 済み・未挑戦などの進捗ステータス表示
2. **問題文ビューア**
   - 日本語 / 英語の問題文表示（JCEF ベースで HTML・数式・表を綺麗に描画）
   - 実行時間制限・メモリ制限・入出力サンプルの確認
3. **ワークスペース生成 & ローカルテスト実行**
   - 問題ごとのディレクトリ / テンプレートコード自動生成（Go は `main.go` + `go.mod` 等）
   - サンプル入出力の自動取得と一括実行・差分（Diff）比較（AC / WA / TLE / RE 判定）
   - カスタムテストケースの追加実行
4. **AOJ アカウント連携 & 提出**
   - セッション認証（資格情報は IntelliJ の `PasswordSafe` で安全に保管）
   - ワンクリック提出とジャッジ結果（Verdict・実行時間・メモリ・ケース詳細）の自動ポーリング表示

## 開発環境要件

- **JDK 21**（IntelliJ Platform 2024.3+ 向けビルドに必須）
- **Gradle 9.x**（IntelliJ Platform Gradle Plugin `2.20.1` 対応）
- （Go のローカル実行テストを行う場合）**Go ツールチェイン**

### セットアップ例（macOS / Homebrew）

```bash
brew install openjdk@21 gradle
```

Gradle Wrapper を生成する場合：

```bash
gradle wrapper --gradle-version=9.4.0
```

## ビルド・動作確認コマンド

### 1. デフォルト（IntelliJ IDEA Community サンドボックス）で起動

```bash
./gradlew runIde
```

### 2. ローカルにインストール済みの GoLand 上で起動

```bash
./gradlew runIde -PlocalIdePath="/Applications/GoLand.app"
```

### 3. GoLand をダウンロード対象に指定してビルド・起動

```bash
./gradlew runIde -PplatformType=GO -PplatformVersion=2025.2.4
```

### 4. テスト実行 & プラグインパッケージ（ZIP）生成

```bash
./gradlew test
./gradlew buildPlugin
```

生成された `build/distributions/aoj-jetbrains-plugin-*.zip` は、任意の JetBrains IDE の **Settings → Plugins → ⚙️ → Install Plugin from Disk...** からインストールできます。

## ドキュメント

- [アーキテクチャ設計・AOJ API 整理・開発ロードマップ](docs/architecture.md)
