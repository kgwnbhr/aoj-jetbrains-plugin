# Changelog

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
