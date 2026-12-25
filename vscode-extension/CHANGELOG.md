# Changelog

All notable changes to the **IDE Switcher** extension will be documented in this file.

## [1.0.13]

### Added
- Built-in support for **WorkBuddy**, **WebStorm**, **GoLand**, and **Android Studio**, plus expanded smart target recommendations with automatic fallback to installed JetBrains IDEs.
- One-click Quick Switch icon button in the editor title bar (toggleable via `ideSwitcher.showEditorTitleButton`).
- Per-project `lastUsed` target memory (remembers the last target IDE per project root).
- Enhanced **JetBrains Toolbox** executable detection on Windows, macOS, and Linux.
- Windows foreground window activation helper to reduce taskbar-only flashing when switching to an already-open IDE.
- Graceful degradation for special editor views: resolves real local files from Git Diff views, and degrades `untitled` / virtual views to opening the project root with clear status messages.
- Demo GIF embedded in README.

### Fixed
- Improved cold-start `.ipynb` (Jupyter Notebook) cursor sync reliability: extended handoff TTL to 45s, ensured Notebook cells are loaded before consuming handoff, and added retry/re-reveal hooks on startup.

## [1.0.11]

### Changed
- Unified extension display name to **IDE Switcher** to avoid truncation in the Extensions sidebar.
- Grouped extension settings into three clean sections (`IDE Switcher`, `IDE Switcher: 路径覆盖（可选）`, `IDE Switcher: 高级`) so optional executable overrides no longer clutter the main settings view.
- Upgraded `IDE Switcher: 查看与配置 IDE 路径` into an interactive QuickPick wizard showing live auto-detection status, file picker selection, one-click reset, and cache re-detection.

### Added
- Bilingual marketplace documentation (`README.md`) and `CHANGELOG.md`.
