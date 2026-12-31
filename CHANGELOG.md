# Changelog

## [0.1.0-beta.14] - 2027-01-01

### Added
- **AC-gated Solutions tab (`解答例` / `Solutions`)**:
  - Added a **`Solutions`** (`解答例`) tab to browse public accepted solutions in the same programming language via AOJ Main API (`/api/solutions/problems/{id}/lang/{lang}` and `/rating`) and Review API (`/api/reviews/{judgeId}`).
  - Strictly gated behind solved (`AC`) status: unsolved problems, logged-out sessions, and Arena (contest) problems remain locked and make zero solution API calls; achieving `AC` unlocks the tab immediately.
  - Supports sorting by **AOJ Rating**, **Fastest (CPU)**, **Shortest (Size)**, and **Lowest Memory**, displays only `public` solutions, and renders selected source code on demand in a read-only IntelliJ syntax-highlighted viewer synced with the control font size setting.

## [0.1.0-beta.13] - 2026-12-31

### Added
- **LaTeX math rendering in Problem Statements**:
  - Bundled offline **KaTeX 0.19.6** (MIT License, with WOFF2 fonts inlined) for JCEF rendering, supporting `$...$`, `$$...$$`, `\(...\)`, `\[...\]`, `align`/`aligned`/`equation`/`gather`, legacy `eqnarray`, math inside `<pre>` blocks (e.g. `ITP2_1_A`), and safe escaping of bare `<` inside formulas (e.g. `$0 \leq S < 86400$`).
  - Added optional `intellij.platform.ui.jcef` module dependency alongside `com.intellij.modules.jcef` to ensure JCEF activates reliably on IntelliJ Platform / GoLand 2026.2+.
  - Added a lightweight Kotlin HTML math fallback (`LatexHtmlFallback`) so formulas still display readably even when JCEF is unavailable or disabled.

## [0.1.0-beta.12] - 2026-12-31

### Fixed
- Fixed horizontal overflow of text fields and the custom template editor in `Settings → Tools → AOJ Companion` by wrapping the settings form in a `Scrollable` viewport-width-tracking container, removing fixed wide minimum sizes on the template panel, and stacking the template hint and reset button vertically.

## [0.1.0-beta.11] - 2026-12-31

### Improved
- Removed the pre-submission confirmation dialog (and its corresponding checkbox in Settings) so clicking **Submit to AOJ** (`AOJ に提出`) submits immediately while keeping duplicate-submission protection active.

## [0.1.0-beta.10] - 2026-12-31

### Added
- **Judge test case verdict breakdown & on-demand testcase inspection (`Submit` tab)**:
  - Replaced the plain text verdict dump with an interactive color-coded **Judge Test Cases** table (`#`, `Case`, `Status`, `CPU`, `Memory`), clearly distinguishing passed (`AC`), failed (`WA`/`TLE`/`RE`/`PE`/`MLE`/`OLE`/`CE`), and skipped (`Skipped` / `未実行`) cases with case names resolved from AOJ Data API headers.
  - Automatically selects the first failing test case (or `#1` on AC) and fetches its **Judge Input** and **Expected Output** on demand from AOJ Data API (capped at 64 KB preview, cached in memory, with graceful handling for private/unavailable test cases).
  - Clicking any row in **My Submissions** history now loads and inspects that past submission's test case breakdown as well.
- **Separate font size settings for problem statements vs. UI controls**:
  - Split the font size setting into **Problem statement font size (px)** (`問題文のフォントサイズ (px)`) and **UI / controls font size (px)** (`コントロールのフォントサイズ (px)`) under `Settings → Tools → AOJ Companion`, scaling buttons, tabs, combo boxes, trees, tables, and text areas independently from problem HTML.

## [0.1.0-beta.9] - 2026-12-31

### Added
- **Configurable font size**: Added a `Font size (px)` (`フォントサイズ (px)`) setting (`9`–`36` px, default `13` px) under `Settings → Tools → AOJ Companion`.
- Changing the font size immediately scales text across all AOJ Tool Window views without restarting or re-fetching from the API: problem statement HTML (headings, body, tables, code blocks), problem browser tree & status bar, local test runner table & I/O panes, and submission verdict/history views.

## [0.1.0-beta.8] - 2026-12-31

### Improved
- Streamlined the Tool Window UI by removing non-essential and duplicate controls:
  - **Header**: Consolidated into a single row (`Open / Create Code` and `Settings` only); moved Login / Logout and display-language selection into `Settings → Tools → AOJ Companion` (submitting while logged out still prompts login automatically).
  - **`Problem` (`問題文`) tab**: Removed the entire header bar (`Open in Browser`, `Reload`, and duplicate `Open / Create Code`), maximizing reading space.
  - **`Test` (`テスト`) tab**: Removed `Run Selected` and `Fetch Samples` buttons (samples load automatically).
  - **`Submit` (`提出`) tab**: Removed the redundant language dropdown, `Detect from Editor`, and `Refresh History` buttons (language is inferred from editor/settings and history refreshes automatically).

## [0.1.0-beta.7] - 2026-12-31

### Added
- **Per-language `[AC]` tracking**: By default, `[AC]` badges, progress counts (e.g. `Go AC`), and `Unsolved / Solved` filters now reflect only solutions accepted in the currently configured default programming language via the AOJ Analytic API (`GET /solution_records/users/{userId}/languages/{language}`).
- Added a setting (`Settings → Tools → AOJ Companion`) to toggle between current-language-only AC tracking (default) and all-languages AC tracking, with instant UI refresh when changing the language or setting.
- Newly accepted submissions immediately update per-language `[AC]` status locally without waiting for Analytic API propagation.

## [0.1.0-beta.6] - 2026-12-31

### Added
- **Live UI localization (日本語 / English)**: All Tool Window tabs, buttons, dropdowns, table headers, dialogs, status messages, and settings labels now switch immediately according to the configured display language (`AojBundle.properties` / `AojBundle_ja.properties`).
- Added a Quick Start guide to `README.md` and refreshed UI screenshots to reflect localized Japanese labels.

## [0.1.0-beta.5] - 2026-12-31

### Improved
- Implemented `AutoCloseable` on `AojApiClient` and `Disposable` on `AojApiService` to cleanly close the internal Java `HttpClient` threads, clear caches/cookies, and release auth listeners on plugin unload or IDE shutdown.

## [0.1.0-beta.4] - 2026-12-31

### Fixed
- Fixed `AojLoginDialog` getting stuck at `"Authenticating..."` regardless of login success or failure by passing the dialog's `ModalityState.stateForComponent(contentPane)` to `ApplicationManager.invokeLater(...)` (default `NON_MODAL` callbacks were blocked until the modal dialog closed).
- Improved login dialog status/error display (neutral color while authenticating, red wrapped error text on failure, disabled input fields during authentication).

## [0.1.0-beta.3] - 2026-12-31

### Fixed
- **GoLand / IntelliJ Platform 2026.2+ compatibility**: Declared optional dependency on `com.intellij.modules.jcef` (`META-INF/aoj-jcef.xml`) and isolated all JCEF references in `JcefHtmlViewFactory` with safe `Throwable` fallback to Swing HTML, resolving `NoClassDefFoundError: com/intellij/ui/jcef/JBCefApp`.
- **Gson packaging**: Explicitly bundled `com.google.code.gson:gson:2.11.0` inside the plugin distribution to prevent `PluginClassLoader` resolution failures on 2026.x IDEs.
- **Action & Deprecated API cleanup**: Implemented `getActionUpdateThread()` (`BGT`) on plugin actions, replaced deprecated `DynamicBundle` constructor and `FileEditorManager.openFile(VirtualFile, boolean)`, and standardized combo box renderers.
- Verified compatibility against **GoLand 2026.3.2 (`GO-263.9005.82`)** with JetBrains Plugin Verifier (0 compatibility issues, 0 deprecated API usages).

## [0.1.0-beta.2] - 2026-12-31

### Fixed
- Fixed IntelliJ Platform 2025.2+ threading and `TransactionGuard` handling (`WriteIntentReadAction` / `ModalityState.nonModal()`) when opening solution files and reading/saving active editor documents before running tests or submitting.
- Preserved row selection in the `Test` tab after running test cases so Input / Expected / Actual outputs remain visible automatically.

### Documentation
- Added UI screenshots of all four tabs (`Browse`, `Problem`, `Test`, `Submit`) to `README.md`.
- Updated `README.md` features section for readability and added explicit disclaimer and AI-assisted development notice to `README.md` and `plugin.xml`.

## [0.1.0-beta.1] - 2026-12-31

Initial preview release of **AOJ Companion** (unofficial Aizu Online Judge plugin for JetBrains IDEs).

### Added
- **AOJ API Client**: Supports migrated Main API (`https://onlinejudge.u-aizu.ac.jp/api`), Resource API, and Data API with concurrency limiting, request pacing, TTL caching, GET retry, and HTML sample fallback parsing.
- **Problem Browser (`Browse` tab)**: On-demand tree browsing for Courses, Challenges, Arena (including direct Arena ID input), Problem Search, and Volumes with `[AC]` status and filtering.
- **Problem Statement Viewer (`Problem` tab)**: Japanese / English switching with automatic fallback and light/dark IDE theme styling via JCEF (with Swing HTML fallback).
- **Workspace Generator & Local Test Runner (`Test` tab)**: Go-first solution scaffolding (`main.go` + optional `go.mod`, 1 problem per directory) plus C++23, Python 3, Rust, and Java presets; single-build local execution, timeout enforcement (TLE), custom test cases, output comparison, and built-in Diff viewer.
- **Authentication & Submission (`Submit` tab)**: HTTPS session authentication stored securely in IDE `PasswordSafe`, confirmation dialog & duplicate-submission guard, normal and Arena submissions, progressive verdict polling, compile/runtime error details, case-by-case verdicts, and submission history.
- **Settings & Actions**: `Settings → Tools → AOJ Companion` configuration page and `Tools → AOJ Companion` quick actions.
