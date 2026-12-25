# IDE Switcher

Switch seamlessly between **Antigravity IDE / Cursor / VS Code / WorkBuddy** and **JetBrains IDEs** (IntelliJ IDEA, PyCharm, WebStorm, GoLand, Android Studio, etc.) with exact file, line, and column preservation.

![IDE Switcher Demo](https://raw.githubusercontent.com/Namialways/ide-switcher/master/vscode-extension/media/demo.gif)

> Works standalone for one-way jumping on regular source files. Install the companion [JetBrains Plugin](https://github.com/Namialways/ide-switcher/releases/latest) for two-way switching and exact Jupyter Notebook (`.ipynb`) cell syncing.

## Keybindings

| Action | Windows / Linux | macOS |
| --- | --- | --- |
| Quick Switch (Default / Smart / Last Used) | `Ctrl+Alt+1` | `Cmd+Alt+1` |
| Choose Target IDE | `Ctrl+Alt+2` | `Cmd+Alt+2` |

You can customize shortcuts in Keyboard Shortcuts (`Ctrl+K Ctrl+S`) by searching `IDE Switcher`, or via the link in Extension Settings.

## Features

- **Exact Cursor Sync**: Automatically handles 0-based / 1-based line and column differences, including Jupyter Notebook cells.
- **One-Click Visual Triggers**: Quick Switch icon button in the editor title bar (toggleable via `ideSwitcher.showEditorTitleButton`) and status bar entry.
- **Per-Project Memory**: Remembers your last-used target IDE per workspace/project root when `defaultTarget` is set to `lastUsed`.
- **Project Context & Graceful Degradation**: Opens the project root alongside the current file; resolves real files from Git Diff views and gracefully degrades `untitled` / virtual views to opening the project root.
- **Auto-Save Before Switch**: Saves modified files before jumping to keep content and line numbers in sync.
- **Smart Auto-Detection (incl. JetBrains Toolbox)**: Automatically locates IntelliJ IDEA, PyCharm, WebStorm, GoLand, Android Studio, Antigravity IDE, Cursor, VS Code, and WorkBuddy across PATH, Windows Registry, JetBrains Toolbox, and standard install directories.
- **Interactive Path Wizard**: Run `IDE Switcher: 查看与配置 IDE 路径` from the Command Palette to inspect detection status or pick an executable directly.
- **Smart Target Recommendation**: Automatically recommends IDEA, PyCharm, WebStorm, GoLand, or Android Studio based on file type and project markers, falling back to an installed JetBrains IDE if the recommended one is absent.
- **Windows Foreground Activation**: Automatically raises/activates existing target IDE windows on Windows to reduce taskbar-only flashing.
- **Custom External IDEs**: Extend support to Windsurf, Trae, or other CLI-compatible editors via `ideSwitcher.customTargets`.

---

# IDE Switcher（中文说明）

在 **Antigravity IDE / Cursor / VS Code / WorkBuddy** 与 **JetBrains**（IntelliJ IDEA、PyCharm、WebStorm、GoLand、Android Studio 等）之间一键跳转当前文件，并精准定位到原来的行号与列号。

> 单侧安装即可对普通代码文件实现单向精准跳转；同时安装 [JetBrains 端插件](https://github.com/Namialways/ide-switcher/releases/latest) 可获得双向互跳与 `.ipynb` 单元格精准定位。

## 快捷键

| 功能 | Windows / Linux | macOS |
| --- | --- | --- |
| 一键跳转（默认 / 智能推荐 / 按项目记住上次目标） | `Ctrl+Alt+1` | `Cmd+Alt+1` |
| 选择目标 IDE | `Ctrl+Alt+2` | `Cmd+Alt+2` |

## 主要能力

- **精准定位**：跳转后光标落在原行列（自动处理坐标基准差异，支持 Notebook 单元格定位）
- **一键可视化入口**：编辑器标题栏右上角一键跳转图标 + 底部状态栏快捷按钮（均可在设置中开关）
- **按项目记住目标**：`上次使用的目标 IDE` 按项目根目录独立记忆
- **保留上下文与友好降级**：默认带上项目根目录；Git Diff 自动还原本地文件，未保存/虚拟视图友好降级打开项目根目录
- **自动探测与路径向导**：支持 JetBrains Toolbox 路径探测，内置 IDEA / PyCharm / WebStorm / GoLand / Android Studio / Antigravity / Cursor / VS Code / WorkBuddy，并可通过命令 `IDE Switcher: 查看与配置 IDE 路径` 交互式管理
- **Windows 窗口前置激活**：跳转已打开窗口时自动尝试前置，减少任务栏只闪不弹的情况
- **智能推荐与自定义目标**：按文件与项目标志智能推荐 JetBrains 目标，并支持扩展自定义外部 IDE

## License

[GPL-3.0](./LICENSE) · [GitHub Repository](https://github.com/Namialways/ide-switcher)
