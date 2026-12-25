# IDE Switcher

在 **JetBrains**（IntelliJ IDEA / PyCharm / WebStorm / GoLand 等）与 **Antigravity IDE / Cursor / VS Code / WorkBuddy** 之间一键跳转：打开同一文件，并定位到原来的**行号与列号**。

![IDE Switcher Demo](vscode-extension/media/demo.gif)

单侧安装即可单向精准跳转普通代码文件；两端都安装可获得**双向互跳**与 **Jupyter Notebook（`.ipynb`）单元格精准同步**体验，适合在 AI 编辑器里写代码、在 JetBrains 里调试/重构的工作流。

## 安装

> 当前从 GitHub Release 离线安装。计划上架 **VS Code Marketplace** 与 **JetBrains Marketplace**，上架后会在此补充一键安装入口。

从 [Releases](https://github.com/Namialways/ide-switcher/releases/latest) 下载安装包：

| 端 | 文件 | 安装方式 |
| --- | --- | --- |
| Antigravity / Cursor / VS Code / WorkBuddy | `ide-switcher-x.y.z.vsix` | 扩展面板（`Ctrl+Shift+X`）→ `...` → **Install from VSIX...** |
| JetBrains（2024.2+） | `ide-switcher-jetbrains-x.y.z.zip` | **Settings → Plugins → 齿轮 → Install Plugin from Disk...** |

## 快捷键

两端默认一致（均可改）：

| 功能 | Windows / Linux | macOS |
| --- | --- | --- |
| 一键跳转（默认 / 智能推荐 / 上次目标） | `Ctrl+Alt+1` | `Cmd+Alt+1` |
| 选择目标 IDE | `Ctrl+Alt+2` | `Cmd+Alt+2` |

也可在编辑器右上角/主工具栏一键按钮、底部状态栏、编辑器右键菜单与项目树右键菜单中使用。

**修改快捷键**

- **VS Code 系**：扩展设置页打开快捷键链接，或 `Ctrl+K Ctrl+S` 搜索 `IDE Switcher`
- **JetBrains**：**Settings → Tools → IDE Switcher** 页内链接，或 **Settings → Keymap** 搜索 `IDE Switcher`

## 功能概览

- **精准定位**：自动处理 0-based / 1-based 行列差异，支持 Jupyter Notebook 单元格精准定位
- **一键可视化入口**：VS Code 端提供编辑器标题栏右上角图标与底部状态栏按钮；JetBrains 端提供主工具栏右上角一键跳转图标（均可在设置中关闭）
- **按项目记住目标**：`上次使用的目标 IDE` 按项目根目录独立记忆，跨项目切换不串台
- **保留项目上下文与友好降级**：同时传入项目根与当前文件；Git Diff 视图自动还原真实本地文件，`untitled`/反编译/虚拟视图友好降级打开项目根
- **跳转前自动保存**：减少两端内容与行号不同步
- **自动探测路径（含 JetBrains Toolbox）**：按「手动配置 → PATH → 注册表（Windows）→ JetBrains Toolbox → 常见目录」查找内置 IDE（IDEA / PyCharm / WebStorm / GoLand / Android Studio / Antigravity / Cursor / VS Code / WorkBuddy）
- **智能推荐**：按文件类型与项目标志自动匹配 IDEA / PyCharm / WebStorm / GoLand / Android Studio，未安装时自动回退到本机可用 JetBrains IDE
- **自定义目标**：可添加 Windsurf、Trae 等任意兼容 CLI 参数的外部 IDE
- **流畅体验**：路径缓存、Windows 窗口自动前置激活（缓解任务栏闪烁）、短时防连按

## 要求

- **VS Code 系**：VS Code / Cursor / Antigravity / WorkBuddy 等兼容 VS Code 扩展的编辑器（`engines.vscode` ≥ 1.85）
- **JetBrains**：IntelliJ 平台 IDE 2024.2+（`sinceBuild` 242）
- 本机已安装并希望互跳的目标 IDE

## 许可证

[GPL-3.0](./LICENSE)

你可以自由使用、修改和分发本软件；若你分发修改版或基于本软件的衍生作品，也必须以 GPL-3.0 开源，并保留版权与许可声明。
