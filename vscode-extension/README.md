# IDE Switcher

在 **Antigravity IDE / Cursor / VS Code** 与 **JetBrains**（IntelliJ IDEA、PyCharm、WebStorm、GoLand 等）之间一键跳转当前文件，并定位到原来的行号与列号。

> 需同时安装 [JetBrains 端插件](https://github.com/Namialways/ide-switcher/releases/latest) 才能双向跳转。

## 快捷键

| 功能 | Windows / Linux | macOS |
| --- | --- | --- |
| 一键跳转 | `Ctrl+Alt+1` | `Cmd+Alt+1` |
| 选择目标 IDE | `Ctrl+Alt+2` | `Cmd+Alt+2` |

可在扩展设置页打开快捷键配置，或在键盘快捷方式中搜索 `IDE Switcher`。

## 主要能力

- 跳转后光标落在原行列（自动处理坐标基准差异）
- 默认带上项目根目录，避免目标 IDE 只打开单个文件
- 跳转前可自动保存
- 自动探测本机 Antigravity / Cursor / VS Code / IDEA / PyCharm 等路径
- 按文件类型与项目标志智能推荐 JetBrains 目标
- 支持自定义其它外部 IDE
- 路径缓存与防连按，减少卡顿机器上的重复启动

## 安装

- **商店**（计划中）：VS Code Marketplace / Open VSX
- **现在**：从 [GitHub Releases](https://github.com/Namialways/ide-switcher/releases/latest) 下载 `.vsix`，在扩展面板选择 **Install from VSIX...**

许可证：[GPL-3.0](https://github.com/Namialways/ide-switcher/blob/master/LICENSE)。更多说明见仓库 [README](https://github.com/Namialways/ide-switcher#readme)。
