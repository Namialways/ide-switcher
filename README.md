# IDE Switcher — 双向 IDE 快速跳转套件

在 **JetBrains 全家桶（IntelliJ IDEA / PyCharm 等）** 与 **主流 AI 编程工具（Antigravity IDE / Cursor / VS Code）** 之间一键跳转当前编辑的文件，并精准定位到原代码的**行号与列号**。

无需上架商店，两端均直接支持**离线本地导入**。

---

## 离线安装包位置

1. **Antigravity IDE / Cursor / VS Code 端**：
   - `vscode-extension/ide-switcher-1.0.4.vsix`
   - **导入方式**：打开扩展面板（`Ctrl+Shift+X`）→ 右上角 **`...`** → **Install from VSIX...** → 选中上述 `.vsix` 文件。

2. **JetBrains 端（IDEA / PyCharm / WebStorm / GoLand 等，2024.2+）**：
   - `jetbrains-plugin/build/distributions/ide-switcher-jetbrains-1.0.4.zip`
   - **导入方式**：**Settings → Plugins → 右上角齿轮 ⚙ → Install Plugin from Disk...** → 选中上述 `.zip` 文件。

---

## 默认快捷键 & 如何自由修改

两端统一提供两个快捷命令（同时在编辑器右键菜单、项目文件树右键菜单中可见）：

| 功能 | 默认快捷键 | 说明 |
| :--- | :--- | :--- |
| **一键跳转（Quick Switch）** | `Ctrl + Alt + 1` | 直接跳转到默认/智能推荐/上次使用的 IDE |
| **选择目标 IDE（Choose IDE）** | `Ctrl + Alt + 2` | 弹出目标 IDE 列表，自由选择跳转 |

### 修改快捷键方式
- **Antigravity IDE / Cursor / VS Code**：直接在插件设置页（`@ext:local-dev.ide-switcher`）点击 **“点击此处修改 IDE Switcher 快捷键”** 链接，或按 `Ctrl + K Ctrl + S` 搜索 `IDE Switcher` 修改。
- **JetBrains（IDEA / PyCharm 等）**：在 **Settings → Tools → IDE Switcher** 页面顶部点击 **“点击此处直接前往 Keymap 修改 IDE Switcher 快捷键...”** 链接，或直接前往 **Settings → Keymap** 搜索 `IDE Switcher` 修改。

---

## 内置避坑能力

- **精准行列定位**：自动完成 0-based → 1-based 转换，跳转后光标精确落在原行列。
- **保留项目上下文**：默认同时传入项目根目录与当前文件，避免目标 IDE 只打开孤立单文件。
- **跳转前自动保存**：默认开启 `autoSaveBeforeSwitch`，防止未保存修改导致两端内容与行号不同步。
- **免 PATH 自动探测**：自动按 `手动配置 > PATH > Windows 注册表 > 常见目录` 顺序定位 `Antigravity IDE`、`Cursor`、`VS Code`、`IDEA`、`PyCharm`，并自动将 `.cmd`/`.bat` 解析为真实 `.exe`，避免黑框闪烁与空格/中文路径截断。
- **Java / Python 智能推荐**：在 Antigravity IDE / Cursor 中按一键跳转时，默认根据文件后缀与项目标志文件（`pom.xml` / `build.gradle` → IDEA，`pyproject.toml` / `requirements.txt` → PyCharm）智能匹配目标 IDE。
- **支持自定义扩展**：可在设置中添加任意其他外部 IDE（如 Windsurf、WebStorm、GoLand 等）。
- **低配/卡顿机器专项优化（1.0.3+）**：
  - **路径探测持久化缓存**：首次自动探测成功后持久化缓存，重启 IDE 后 1ms 校验命中，不再重复查询注册表；若升级换目录导致路径失效会自动回退重新探测。
  - **后台线程零阻塞**：JetBrains 端路径探测与启动均在后台线程执行，配合状态栏轻量提示，绝不卡顿编辑界面，也不抢前台焦点。
  - **1.5 秒智能防连按冷却**：防止卡顿冷启动期间手抖连按触发多次启动；仅拦截“同一目标 IDE + 同一文件”的重复连按，换文件或换目标立即放行。
