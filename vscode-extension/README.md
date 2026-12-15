# IDE Switcher (VS Code / Antigravity IDE / Cursor)

在 Antigravity IDE、Cursor、VS Code 与 JetBrains（IDEA / PyCharm 等）之间一键切换当前文件并精准定位行号列号。

## 默认快捷键（均可在设置页一键跳转修改）
- `Ctrl + Alt + 1`：一键跳转到默认/智能推荐 IDE
- `Ctrl + Alt + 2`：弹出菜单选择目标 IDE

## 性能与防卡顿特性（1.0.3+）
- 首次自动探测路径后持久化缓存（重启秒命中，路径失效自动重探）。
- 1.5 秒智能防连按冷却（仅拦截同一目标 IDE + 同一文件重复连按）。
- 底部状态栏轻量加载提示，不抢焦点。
