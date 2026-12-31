# Changelog

## [0.1.1] - 2027-01-01

### Added
- **Previous / Next problem navigation (`←` / `→`)**:
  - Added compact `←` / `→` navigation buttons to the Tool Window header so you can move directly to the previous or next problem from any tab (`Problem`, `Test`, `Submit`, `Solutions`) without returning to the `Browse` tab.
  - Seamlessly walks across topic boundaries within Courses (e.g. `ITP1_1_D` → `ITP1_2_A`) as well as Challenges, Arena, Search, and Volume lists, while respecting the active `All` / `Unsolved` / `Solved` filter even right after getting `AC`.
  - Hover tooltips preview the previous/next problem ID and title.

## [0.1.0] - 2027-01-01

Initial release of **AOJ Companion** (unofficial Aizu Online Judge plugin for JetBrains IDEs).

### Added
- **AOJ API Client**: Supports migrated Main API (`https://onlinejudge.u-aizu.ac.jp/api`), Resource API, Data API, and Analytic API with concurrency limiting (max 2), request pacing, TTL caching, GET-only retries, clean `Disposable` shutdown, and HTML sample fallback parsing.
- **Problem Browser (`Browse` / `問題一覧` tab)**: On-demand tree browsing for Courses, Challenges, Arena (including direct Arena ID input), Problem Search, and Volumes with per-language `[AC]` tracking (configurable to all languages) and Unsolved/Solved filtering.
- **Problem Statement Viewer (`Problem` / `問題文` tab)**: Japanese / English display with automatic fallback, IDE light/dark theme styling, offline bundled **KaTeX 0.19.6** (MIT License) LaTeX rendering in JCEF (plus lightweight HTML math fallback for Swing), and dedicated problem-statement font size configuration.
- **Workspace Generator & Local Test Runner (`Test` / `テスト` tab)**: Go-first solution scaffolding (`main.go` + optional `go.mod`, 1 problem per directory) plus C++23, Python 3, Rust, and Java presets; automatic sample fetching, single-build local execution, timeout enforcement (TLE), custom test cases, configurable whitespace/float output comparison, and built-in IDE Diff viewer.
- **Authentication & Submission (`Submit` / `提出` tab)**: HTTPS session authentication managed in `Settings → Tools → AOJ Companion` with credentials stored securely in IDE `PasswordSafe`; one-click submission with duplicate-submit protection, progressive verdict polling, color-coded judge test case breakdown (`AC` / failed / skipped), on-demand judge testcase input/expected preview (capped at 64 KB), compile/runtime error details, and clickable submission history.
- **AC-Gated Community Solutions (`Solutions` / `解答例` tab)**: Unlocks only after solving (`AC`) the problem (disabled for unsolved, logged-out, and Arena problems); lists same-language `public` accepted solutions sortable by AOJ Rating, CPU Time, Code Size, and Memory with on-demand syntax-highlighted read-only viewing.
- **Localization & Customization**: Live Japanese / English UI switching, separate font size controls for problem statements vs. UI controls, custom code templates, custom build/run commands, and keyboard-bindable actions under `Tools → AOJ Companion`.
- **Compatibility**: Verified `Compatible` against GoLand 2026.3.2 (`GO-263.9005.82`) with optional `com.intellij.modules.jcef` / `intellij.platform.ui.jcef` support and bundled Gson (compatible with JetBrains IDEs 2024.3+).
