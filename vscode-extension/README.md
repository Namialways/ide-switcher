# IDE Switcher

Switch seamlessly between **Antigravity IDE / Cursor / VS Code / WorkBuddy** and **JetBrains IDEs** (IntelliJ IDEA, PyCharm, WebStorm, GoLand, Android Studio, etc.) with exact file, line, and column preservation.

![IDE Switcher Demo](https://raw.githubusercontent.com/Namialways/ide-switcher/master/vscode-extension/media/demo.gif)

> Install the companion [JetBrains Plugin](https://github.com/Namialways/ide-switcher/releases/latest) for two-way switching.

## Keybindings

| Action | Windows / Linux | macOS |
| --- | --- | --- |
| Quick Switch (Default / Smart / Last Used) | `Ctrl+Alt+1` | `Cmd+Alt+1` |
| Choose Target IDE | `Ctrl+Alt+2` | `Cmd+Alt+2` |

You can customize shortcuts in Keyboard Shortcuts (`Ctrl+K Ctrl+S`) by searching `IDE Switcher`, or via the link in Extension Settings.

## Features

- **Exact Cursor Sync**: Automatically handles 0-based / 1-based line and column differences.
- **Project Context Preserved**: Opens the project root alongside the current file so the target IDE does not open an isolated file.
- **Auto-Save Before Switch**: Saves modified files before jumping to keep content and line numbers in sync.
- **Smart Auto-Detection**: Automatically locates Antigravity, Cursor, VS Code, IntelliJ IDEA, PyCharm, and more.
- **Interactive Path Wizard**: Run `IDE Switcher: 查看与配置 IDE 路径` from the Command Palette to inspect detection status or pick an executable directly.
- **Smart Target Recommendation**: Recommends IDEA or PyCharm based on file extension and project markers (e.g. `pom.xml`, `build.gradle`, `pyproject.toml`).
- **Custom External IDEs**: Extend support to Windsurf, Trae, or other CLI-compatible editors via `ideSwitcher.customTargets`.

---

# IDE Switcher（中文说明）

在 **Antigravity IDE / Cursor / VS Code** 与 **JetBrains**（IntelliJ IDEA、PyCharm、WebStorm、GoLand 等）之间一键跳转当前文件，并精准定位到原来的行号与列号。

> 需同时安装 [JetBrains 端插件](https://github.com/Namialways/ide-switcher/releases/latest) 才能实现双向互跳。

## 快捷键

| 功能 | Windows / Linux | macOS |
| --- | --- | --- |
| 一键跳转（默认 / 智能推荐 / 上次目标） | `Ctrl+Alt+1` | `Cmd+Alt+1` |
| 选择目标 IDE | `Ctrl+Alt+2` | `Cmd+Alt+2` |

## 主要能力

- **精准定位**：跳转后光标落在原行列（自动处理坐标基准差异）
- **保留项目上下文**：默认带上项目根目录，避免目标 IDE 只打开孤立单文件
- **跳转前自动保存**：减少两端文件内容与行号不同步
- **自动探测与路径向导**：自动探测本机 IDE 路径，也支持通过命令 `IDE Switcher: 查看与配置 IDE 路径` 查看探测状态或弹窗选择可执行文件
- **智能推荐与自定义目标**：按文件与项目标志智能推荐 JetBrains 目标，并支持扩展自定义外部 IDE

## License

[GPL-3.0](./LICENSE) · [GitHub Repository](https://github.com/Namialways/ide-switcher)
