# IDE Switcher

在 **JetBrains**（IntelliJ IDEA / PyCharm / WebStorm / GoLand 等）与 **Antigravity IDE / Cursor / VS Code / WorkBuddy** 之间一键跳转：打开同一文件，并定位到原来的**行号与列号**。

![IDE Switcher Demo](vscode-extension/media/demo.gif)

两端都需要安装对应插件；适合在 AI 编辑器里写代码、在 JetBrains 里调试/重构的双向工作流。

## 安装

> 当前从 GitHub Release 离线安装。计划上架 **VS Code Marketplace** 与 **JetBrains Marketplace**，上架后会在此补充一键安装入口。

从 [Releases](https://github.com/Namialways/ide-switcher/releases/latest) 下载安装包：

| 端 | 文件 | 安装方式 |
| --- | --- | --- |
| Antigravity / Cursor / VS Code | `ide-switcher-x.y.z.vsix` | 扩展面板（`Ctrl+Shift+X`）→ `...` → **Install from VSIX...** |
| JetBrains（2024.2+） | `ide-switcher-jetbrains-x.y.z.zip` | **Settings → Plugins → 齿轮 → Install Plugin from Disk...** |

## 快捷键

两端默认一致（均可改）：

| 功能 | Windows / Linux | macOS |
| --- | --- | --- |
| 一键跳转（默认 / 智能推荐 / 上次目标） | `Ctrl+Alt+1` | `Cmd+Alt+1` |
| 选择目标 IDE | `Ctrl+Alt+2` | `Cmd+Alt+2` |

也可在编辑器右键菜单、项目树右键菜单中使用。

**修改快捷键**

- **VS Code 系**：扩展设置页打开快捷键链接，或 `Ctrl+K Ctrl+S` 搜索 `IDE Switcher`
- **JetBrains**：**Settings → Tools → IDE Switcher** 页内链接，或 **Settings → Keymap** 搜索 `IDE Switcher`

## 功能概览

- **精准定位**：自动处理 0-based / 1-based 行列差异
- **保留项目上下文**：同时传入项目根与当前文件，避免只打开孤立单文件
- **跳转前自动保存**：减少两端内容与行号不同步
- **自动探测路径**：按「手动配置 → PATH → 注册表（Windows）→ 常见目录」查找常用 IDE；`.cmd` / `.bat` 会解析为真实可执行文件
- **智能推荐**：按文件类型与项目标志（如 `pom.xml` / `build.gradle` → IDEA，`pyproject.toml` / `requirements.txt` → PyCharm）推荐目标
- **自定义目标**：可添加 WebStorm、GoLand、Windsurf 等其它外部 IDE
- **防卡顿**：路径缓存、后台启动、短时防连按，降低低配机器上的卡顿与重复启动

## 要求

- **VS Code 系**：VS Code / Cursor / Antigravity 等兼容 VS Code 扩展的编辑器（`engines.vscode` ≥ 1.85）
- **JetBrains**：IntelliJ 平台 IDE 2024.2+（`sinceBuild` 242）
- 本机已安装并希望互跳的目标 IDE

## 许可证

[GPL-3.0](./LICENSE)

你可以自由使用、修改和分发本软件；若你分发修改版或基于本软件的衍生作品，也必须以 GPL-3.0 开源，并保留版权与许可声明。
