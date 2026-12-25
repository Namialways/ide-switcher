import * as fs from 'fs';
import * as path from 'path';
import * as vscode from 'vscode';
import {
  consumeMatchingHandoff,
  JumpHandoffPayload,
  matchNotebookCellLine,
  writeJumpHandoff,
} from './handoff';
import { buildLaunchSpec, LaunchCooldown, launchIde } from './launcher';
import {
  clearDetectionCache,
  detectCurrentHostId,
  recommendJetBrainsTarget,
  resolveAllTargets,
  resolveSingleTarget,
} from './targetResolver';
import { BUILTIN_TARGETS, IdeTargetConfig, JumpContext } from './types';

const LAST_TARGET_KEY = 'ideSwitcher.lastTargetId';
const LAST_TARGET_BY_PROJECT_KEY = 'ideSwitcher.lastTargetByProject';
const DETECTED_CACHE_KEY = 'ideSwitcher.detectedPathCache';
const launchCooldown = new LaunchCooldown(1500);

function normalizeProjectKey(projectRoot?: string): string | undefined {
  if (!projectRoot) {
    return undefined;
  }
  const normalized = path.resolve(projectRoot).replace(/[\\/]+$/, '');
  return process.platform === 'win32' ? normalized.toLowerCase() : normalized;
}

function getLastTargetForProject(
  extContext: vscode.ExtensionContext,
  projectRoot?: string
): string | undefined {
  const key = normalizeProjectKey(projectRoot);
  if (key) {
    const map = extContext.globalState.get<Record<string, string>>(LAST_TARGET_BY_PROJECT_KEY);
    if (map?.[key]) {
      return map[key];
    }
  }
  return extContext.globalState.get<string>(LAST_TARGET_KEY);
}

async function saveLastTargetForProject(
  extContext: vscode.ExtensionContext,
  targetId: string,
  projectRoot?: string
): Promise<void> {
  await extContext.globalState.update(LAST_TARGET_KEY, targetId);
  const key = normalizeProjectKey(projectRoot);
  if (key) {
    const prev = extContext.globalState.get<Record<string, string>>(LAST_TARGET_BY_PROJECT_KEY) ?? {};
    const next = { ...prev, [key]: targetId };
    // 防止无限增长，最多保留最近 100 个项目记录
    const keys = Object.keys(next);
    if (keys.length > 100) {
      delete next[keys[0]];
    }
    await extContext.globalState.update(LAST_TARGET_BY_PROJECT_KEY, next);
  }
}

function getConfig() {
  const cfg = vscode.workspace.getConfiguration('ideSwitcher');
  // 向后兼容旧版对象配置 ideSwitcher.paths，同时优先读取新版平铺配置 ideSwitcher.path.<id>
  const legacyPaths = cfg.get<Record<string, string>>('paths', {});
  const mergedPaths: Record<string, string> = { ...legacyPaths };
  for (const meta of BUILTIN_TARGETS) {
    const flatVal = cfg.get<string>(`path.${meta.id}`, '').trim();
    if (flatVal) {
      mergedPaths[meta.id] = flatVal;
    }
  }
  return {
    defaultTarget: cfg.get<string>('defaultTarget', 'smart'),
    autoSaveBeforeSwitch: cfg.get<boolean>('autoSaveBeforeSwitch', true),
    openProjectWithFile: cfg.get<boolean>('openProjectWithFile', true),
    showStatusBar: cfg.get<boolean>('showStatusBar', true),
    paths: mergedPaths,
    customTargets: cfg.get<IdeTargetConfig[]>('customTargets', []),
  };
}

interface CollectedJump {
  context: JumpContext;
  handoff?: JumpHandoffPayload;
}

function buildHandoffFromDocument(
  filePath: string,
  doc: vscode.TextDocument,
  line: number,
  column: number,
  notebook?: vscode.NotebookDocument
): JumpHandoffPayload {
  const safeLine = Math.max(0, Math.min(line, Math.max(0, doc.lineCount - 1)));
  const lineText = doc.lineCount > 0 ? doc.lineAt(safeLine).text : '';
  const prevLine = safeLine > 0 ? doc.lineAt(safeLine - 1).text : '';
  const nextLine = safeLine + 1 < doc.lineCount ? doc.lineAt(safeLine + 1).text : '';

  let globalLine = safeLine;
  let totalLines = Math.max(1, doc.lineCount);

  // 若属于 Notebook，计算当前行在整个 Notebook 中的全局行号与总行数，便于对端精准消歧
  if (notebook && notebook.cellCount > 0) {
    let acc = 0;
    let found = false;
    const targetDocUri = doc.uri.toString();
    for (const cell of notebook.getCells()) {
      const cellLines = Math.max(1, cell.document.lineCount);
      if (!found && cell.document.uri.toString() === targetDocUri) {
        globalLine = acc + safeLine;
        found = true;
      }
      acc += cellLines;
    }
    totalLines = Math.max(1, acc);
  }

  return {
    filePath,
    line: globalLine,
    column: Math.max(0, column),
    totalLines,
    lineText,
    prevLine,
    nextLine,
    timestamp: Date.now(),
  };
}

async function collectJumpContext(
  resourceUri: vscode.Uri | undefined,
  autoSave: boolean,
  openProjectWithFile: boolean
): Promise<CollectedJump | undefined> {
  const editor = vscode.window.activeTextEditor;
  const notebookEditor = vscode.window.activeNotebookEditor;
  const targetUri = resourceUri ?? editor?.document.uri ?? notebookEditor?.notebook.uri;

  let filePath: string | undefined;
  let folderOverride: string | undefined;
  let zeroBasedLine: number | undefined;
  let zeroBasedColumn: number | undefined;
  let omitCliLineCol = false;
  let handoff: JumpHandoffPayload | undefined;
  let workspaceLookupUri: vscode.Uri | undefined = targetUri;

  if (targetUri) {
    if (targetUri.scheme === 'file') {
      const isDir = fs.existsSync(targetUri.fsPath) && fs.statSync(targetUri.fsPath).isDirectory();
      if (isDir) {
        folderOverride = targetUri.fsPath;
      } else {
        filePath = targetUri.fsPath;
        if (editor && editor.document.uri.fsPath === targetUri.fsPath) {
          if (autoSave && editor.document.isDirty) {
            await editor.document.save();
          }
          zeroBasedLine = editor.selection.active.line;
          zeroBasedColumn = editor.selection.active.character;
          handoff = buildHandoffFromDocument(filePath, editor.document, zeroBasedLine, zeroBasedColumn);
        } else if (
          notebookEditor &&
          notebookEditor.notebook.uri.scheme === 'file' &&
          notebookEditor.notebook.uri.fsPath === targetUri.fsPath
        ) {
          // 当前处于 Notebook 视图（未进入单元格编辑态），也自动保存并提取当前选中 Cell 握手信息
          omitCliLineCol = true;
          if (autoSave && notebookEditor.notebook.isDirty) {
            await notebookEditor.notebook.save();
          }
          const selIdx = notebookEditor.selection.start;
          if (selIdx >= 0 && selIdx < notebookEditor.notebook.cellCount) {
            const cellDoc = notebookEditor.notebook.cellAt(selIdx).document;
            handoff = buildHandoffFromDocument(filePath, cellDoc, 0, 0, notebookEditor.notebook);
          }
        }
      }
    } else if (targetUri.scheme === 'vscode-notebook-cell' && targetUri.fsPath) {
      // 通用支持所有 Notebook 单元格（.ipynb / .dib 等），还原其真实本地文件路径
      filePath = targetUri.fsPath;
      omitCliLineCol = true;
      workspaceLookupUri = vscode.Uri.file(filePath);
      if (autoSave && notebookEditor && notebookEditor.notebook.isDirty) {
        await notebookEditor.notebook.save();
      }
      if (editor && editor.document.uri.toString() === targetUri.toString()) {
        zeroBasedLine = editor.selection.active.line;
        zeroBasedColumn = editor.selection.active.character;
        handoff = buildHandoffFromDocument(
          filePath,
          editor.document,
          zeroBasedLine,
          zeroBasedColumn,
          notebookEditor?.notebook
        );
      }
    } else if (targetUri.scheme === 'untitled') {
      vscode.window.setStatusBarMessage(
        'IDE Switcher: 当前为未保存的临时文件，已降级为打开项目根目录',
        4500
      );
    } else if (
      (targetUri.scheme === 'git' || targetUri.scheme === 'gitfs' || targetUri.scheme === 'pr') &&
      targetUri.fsPath &&
      fs.existsSync(targetUri.fsPath) &&
      !fs.statSync(targetUri.fsPath).isDirectory()
    ) {
      // Git Diff / SCM 对比视图：自动还原真实本地文件与光标行列
      filePath = targetUri.fsPath;
      workspaceLookupUri = vscode.Uri.file(filePath);
      if (editor && editor.document.uri.toString() === targetUri.toString()) {
        zeroBasedLine = editor.selection.active.line;
        zeroBasedColumn = editor.selection.active.character;
        handoff = buildHandoffFromDocument(filePath, editor.document, zeroBasedLine, zeroBasedColumn);
      }
    } else {
      vscode.window.setStatusBarMessage(
        `IDE Switcher: 当前为非本地视图（${targetUri.scheme}），已降级为打开项目根目录`,
        4500
      );
    }
  }

  const workspaceFolder = workspaceLookupUri
    ? vscode.workspace.getWorkspaceFolder(workspaceLookupUri) ?? vscode.workspace.workspaceFolders?.[0]
    : vscode.workspace.workspaceFolders?.[0];

  const projectRoot =
    folderOverride ??
    (workspaceFolder?.uri.scheme === 'file' ? workspaceFolder.uri.fsPath : undefined);

  if (!filePath && !projectRoot) {
    if (targetUri?.scheme === 'untitled') {
      vscode.window.showWarningMessage('IDE Switcher: 当前为未保存的临时文件且无已打开的项目目录，请先保存文件后再跳转。');
    } else {
      vscode.window.showWarningMessage('IDE Switcher: 未检测到本地文件或已打开的项目目录。');
    }
    return undefined;
  }

  return {
    context: {
      projectRoot,
      filePath,
      zeroBasedLine,
      zeroBasedColumn,
      openProjectWithFile,
      omitCliLineCol,
    },
    handoff,
  };
}

async function saveExecutableConfig(targetId: string, exePath: string | undefined): Promise<void> {
  const cfg = vscode.workspace.getConfiguration('ideSwitcher');
  const isBuiltin = BUILTIN_TARGETS.some((t) => t.id === targetId);
  if (isBuiltin) {
    await cfg.update(`path.${targetId}`, exePath ?? '', vscode.ConfigurationTarget.Global);
  } else {
    const currentPaths = { ...cfg.get<Record<string, string>>('paths', {}) };
    if (exePath) {
      currentPaths[targetId] = exePath;
    } else {
      delete currentPaths[targetId];
    }
    await cfg.update('paths', currentPaths, vscode.ConfigurationTarget.Global);
  }
  clearDetectionCache();
}

async function selectAndSaveExecutable(target: IdeTargetConfig): Promise<string | undefined> {
  const picked = await vscode.window.showOpenDialog({
    canSelectMany: false,
    openLabel: `选择 ${target.name} 可执行文件`,
    filters: process.platform === 'win32'
      ? { 'Executable': ['exe', 'cmd', 'bat'] }
      : undefined,
  });

  if (!picked || picked.length === 0) {
    return undefined;
  }

  const exePath = picked[0].fsPath;
  await saveExecutableConfig(target.id, exePath);
  return exePath;
}

async function promptAndSaveExecutable(target: IdeTargetConfig): Promise<string | undefined> {
  const action = await vscode.window.showWarningMessage(
    `未自动找到 ${target.name} 的可执行文件路径。是否手动选择其 .exe 文件并记住？`,
    '选择可执行文件',
    '打开设置'
  );

  if (action === '打开设置') {
    await vscode.commands.executeCommand('workbench.action.openSettings', 'ideSwitcher.path');
    return undefined;
  }

  if (action !== '选择可执行文件') {
    return undefined;
  }

  return selectAndSaveExecutable(target);
}

async function executeJump(
  extContext: vscode.ExtensionContext,
  target: IdeTargetConfig & { detected: boolean },
  collected: CollectedJump
): Promise<void> {
  const jumpContext = collected.context;
  const resourceKey = jumpContext.filePath ?? jumpContext.projectRoot ?? '';
  if (launchCooldown.shouldThrottle(target.id, resourceKey)) {
    vscode.window.setStatusBarMessage(
      `$(sync~spin) IDE Switcher: 正在启动 ${target.name}，请稍候...`,
      2000
    );
    return;
  }

  let executable = target.executable;
  if (!executable) {
    const picked = await promptAndSaveExecutable(target);
    if (!picked) {
      return;
    }
    executable = picked;
  }

  // 写入通用跨 IDE 握手文件（供对端在 Notebook 等非标准文本视图中精准定位）
  if (collected.handoff) {
    writeJumpHandoff(collected.handoff);
  }

  const meta = BUILTIN_TARGETS.find((t) => t.id === target.id);
  const spec = buildLaunchSpec(target.kind, executable, jumpContext, meta?.exeNames ?? []);

  vscode.window.setStatusBarMessage(
    `$(sync~spin) IDE Switcher: 正在打开 ${target.name}...`,
    4500
  );

  const projectName = jumpContext.projectRoot ? path.basename(jumpContext.projectRoot) : undefined;
  try {
    await launchIde(spec, projectName);
    await saveLastTargetForProject(extContext, target.id, jumpContext.projectRoot);
  } catch (err) {
    const msg = err instanceof Error ? err.message : String(err);
    vscode.window.showErrorMessage(`IDE Switcher 启动 ${target.name} 失败: ${msg}`);
  }
}

/**
 * 尝试消费通用握手文件并在任意 Notebook 编辑器中精准定位到对应 Cell 与行列。
 * 先确认 Cells 已解析就绪再消费删除握手文件，避免冷启动加载中提前删掉导致定位失败。
 */
async function tryApplyNotebookHandoff(notebookEditor: vscode.NotebookEditor | undefined): Promise<boolean> {
  if (!notebookEditor || notebookEditor.notebook.uri.scheme !== 'file') {
    return false;
  }

  const cells = notebookEditor.notebook.getCells();
  if (cells.length === 0) {
    return false;
  }

  const handoff = consumeMatchingHandoff(notebookEditor.notebook.uri.fsPath);
  if (!handoff) {
    return false;
  }

  const cellLinesList = cells.map((cell) => {
    const doc = cell.document;
    const lines: string[] = [];
    for (let i = 0; i < doc.lineCount; i++) {
      lines.push(doc.lineAt(i).text);
    }
    return lines;
  });

  const match = matchNotebookCellLine(cellLinesList, handoff);
  if (!match) {
    return false;
  }

  const applySelection = async () => {
    const range = new vscode.NotebookRange(match.cellIndex, match.cellIndex + 1);
    notebookEditor.selections = [range];
    notebookEditor.revealRange(range, vscode.NotebookEditorRevealType.InCenter);

    const targetCell = cells[match.cellIndex];
    if (targetCell) {
      const pos = new vscode.Position(match.lineInCell, match.column);
      try {
        await vscode.window.showTextDocument(targetCell.document, {
          selection: new vscode.Range(pos, pos),
          preview: false,
          preserveFocus: false,
        });
      } catch {
        // Markdown Cell 未进入编辑态时 showTextDocument 可能忽略，保留 Cell 选中与滚动即可
      }
    }
  };

  await applySelection();
  // 冷启动时 Notebook 视口可能稍后完成布局，350ms 后复核一次滚动落位
  setTimeout(() => {
    if (vscode.window.activeNotebookEditor === notebookEditor) {
      const range = new vscode.NotebookRange(match.cellIndex, match.cellIndex + 1);
      notebookEditor.revealRange(range, vscode.NotebookEditorRevealType.InCenter);
    }
  }, 350);

  return true;
}

function tryApplyNotebookHandoffWithRetry(notebookEditor: vscode.NotebookEditor | undefined): void {
  void tryApplyNotebookHandoff(notebookEditor).then((applied) => {
    if (applied) {
      return;
    }
    // 冷启动时 Notebook Cells 可能晚于事件完成解析，做两次短延迟复检
    for (const delay of [350, 1200]) {
      setTimeout(() => {
        const target = notebookEditor ?? vscode.window.activeNotebookEditor;
        void tryApplyNotebookHandoff(target);
      }, delay);
    }
  });
}

async function getSingleTargetWithCache(
  extContext: vscode.ExtensionContext,
  targetId: string,
  configuredPaths: Record<string, string>,
  customTargets: IdeTargetConfig[],
  currentHostId?: string
) {
  const cache = { ...(extContext.globalState.get<Record<string, string>>(DETECTED_CACHE_KEY) ?? {}) };
  let dirty = false;
  const target = await resolveSingleTarget(
    targetId,
    configuredPaths,
    customTargets,
    currentHostId,
    cache,
    (id, detectedPath) => {
      if (cache[id] !== detectedPath) {
        cache[id] = detectedPath;
        dirty = true;
      }
    }
  );
  if (dirty) {
    void extContext.globalState.update(DETECTED_CACHE_KEY, cache);
  }
  return target;
}

async function getTargetsWithCache(
  extContext: vscode.ExtensionContext,
  configuredPaths: Record<string, string>,
  customTargets: IdeTargetConfig[],
  currentHostId?: string
) {
  const cache = { ...(extContext.globalState.get<Record<string, string>>(DETECTED_CACHE_KEY) ?? {}) };
  let dirty = false;
  const targets = await resolveAllTargets(
    configuredPaths,
    customTargets,
    currentHostId,
    cache,
    (id, detectedPath) => {
      if (cache[id] !== detectedPath) {
        cache[id] = detectedPath;
        dirty = true;
      }
    }
  );
  if (dirty) {
    void extContext.globalState.update(DETECTED_CACHE_KEY, cache);
  }
  return targets;
}

export function activate(context: vscode.ExtensionContext): void {
  const currentHostId = detectCurrentHostId(vscode.env.appName);

  // 底部状态栏按钮
  const statusBarItem = vscode.window.createStatusBarItem(vscode.StatusBarAlignment.Right, 100);
  statusBarItem.command = 'ideSwitcher.chooseIde';
  statusBarItem.text = '$(arrow-swap) IDE';
  statusBarItem.tooltip = 'IDE Switcher: 切换到其他 IDE（点击选择目标）';

  const refreshStatusBar = () => {
    if (getConfig().showStatusBar) {
      statusBarItem.show();
    } else {
      statusBarItem.hide();
    }
  };
  refreshStatusBar();
  context.subscriptions.push(statusBarItem);
  context.subscriptions.push(
    vscode.workspace.onDidChangeConfiguration((e) => {
      if (e.affectsConfiguration('ideSwitcher.showStatusBar')) {
        refreshStatusBar();
      }
      if (
        e.affectsConfiguration('ideSwitcher.path') ||
        e.affectsConfiguration('ideSwitcher.paths')
      ) {
        clearDetectionCache();
      }
    })
  );

  // 监听 Notebook 切换、打开与窗口重新聚焦，消费通用跨 IDE 握手文件（零轮询、零常驻开销）
  context.subscriptions.push(
    vscode.window.onDidChangeActiveNotebookEditor((nbEditor) => {
      tryApplyNotebookHandoffWithRetry(nbEditor);
    }),
    vscode.workspace.onDidOpenNotebookDocument((nbDoc) => {
      const matchedEditor = vscode.window.visibleNotebookEditors.find(
        (ed) => ed.notebook.uri.toString() === nbDoc.uri.toString()
      );
      tryApplyNotebookHandoffWithRetry(matchedEditor ?? vscode.window.activeNotebookEditor);
    }),
    vscode.window.onDidChangeWindowState((state) => {
      if (state.focused) {
        tryApplyNotebookHandoffWithRetry(vscode.window.activeNotebookEditor);
      }
    })
  );
  // 冷启动直接打开目标 Notebook 时也尝试消费（含短暂延迟复检，避免 Cells 尚未加载完）
  tryApplyNotebookHandoffWithRetry(vscode.window.activeNotebookEditor);

  // 命令 1：一键跳转到默认 / 智能推荐 IDE（优先按需探测单个目标，零冗余扫描）
  const quickSwitchDisposable = vscode.commands.registerCommand(
    'ideSwitcher.quickSwitch',
    async (resourceUri?: vscode.Uri) => {
      const cfg = getConfig();
      const collected = await collectJumpContext(
        resourceUri,
        cfg.autoSaveBeforeSwitch,
        cfg.openProjectWithFile
      );
      if (!collected) {
        return;
      }

      let desiredId = cfg.defaultTarget;
      const isSmartMode = desiredId === 'smart';

      if (isSmartMode) {
        desiredId = recommendJetBrainsTarget(collected.context.projectRoot, collected.context.filePath);
      } else if (desiredId === 'lastUsed') {
        desiredId =
          getLastTargetForProject(context, collected.context.projectRoot) ??
          recommendJetBrainsTarget(collected.context.projectRoot, collected.context.filePath);
      }

      let target = await getSingleTargetWithCache(
        context,
        desiredId,
        cfg.paths,
        cfg.customTargets,
        currentHostId
      );

      // 若按需目标不可用（例如推荐的 WebStorm/GoLand 未安装，或设为当前宿主自身），智能回退
      if (!target || !target.detected) {
        const allTargets = await getTargetsWithCache(
          context,
          cfg.paths,
          cfg.customTargets,
          currentHostId
        );
        target =
          allTargets.find((t) => t.id === desiredId && t.detected) ??
          (isSmartMode ? allTargets.find((t) => t.kind === 'jetbrains' && t.detected) : undefined) ??
          allTargets.find((t) => t.detected) ??
          target ??
          allTargets[0];
      }

      if (!target) {
        vscode.window.showWarningMessage('IDE Switcher: 未配置任何可用目标 IDE。');
        return;
      }

      await executeJump(context, target, collected);
    }
  );

  // 命令 2：弹窗选择目标 IDE
  const chooseIdeDisposable = vscode.commands.registerCommand(
    'ideSwitcher.chooseIde',
    async (resourceUri?: vscode.Uri) => {
      const cfg = getConfig();
      const collected = await collectJumpContext(
        resourceUri,
        cfg.autoSaveBeforeSwitch,
        cfg.openProjectWithFile
      );
      if (!collected) {
        return;
      }

      const targets = await getTargetsWithCache(context, cfg.paths, cfg.customTargets, currentHostId);
      const recommendedId = recommendJetBrainsTarget(collected.context.projectRoot, collected.context.filePath);

      const items = targets.map((t) => ({
        label: t.id === recommendedId ? `$(star-full) ${t.name}` : t.name,
        description: t.detected ? t.executable : '未探测到（选中后可手动指定路径）',
        target: t,
      }));

      // 把推荐项排在最前面
      items.sort((a, b) => {
        if (a.target.id === recommendedId) return -1;
        if (b.target.id === recommendedId) return 1;
        return Number(b.target.detected) - Number(a.target.detected);
      });

      const picked = await vscode.window.showQuickPick(items, {
        placeHolder: '选择要打开当前文件的目标 IDE',
      });
      if (!picked) {
        return;
      }

      await executeJump(context, picked.target, collected);
    }
  );

  // 命令 3：交互式查看与配置 IDE 路径
  const configureDisposable = vscode.commands.registerCommand('ideSwitcher.configurePaths', async () => {
    await openPathConfigurationWizard(context, currentHostId);
  });

  // 命令 4：快捷打开快捷键设置并自动过滤 IDE Switcher
  const keybindingsDisposable = vscode.commands.registerCommand('ideSwitcher.openKeybindings', () => {
    vscode.commands.executeCommand('workbench.action.openGlobalKeybindings', 'IDE Switcher');
  });

  context.subscriptions.push(
    quickSwitchDisposable,
    chooseIdeDisposable,
    configureDisposable,
    keybindingsDisposable
  );
}

export function deactivate(): void {
  // 无需额外清理
}

interface PathWizardItem extends vscode.QuickPickItem {
  action: 'target' | 'redetect' | 'openSettings';
  target?: IdeTargetConfig & { detected: boolean };
  manualPath?: string;
}

async function openPathConfigurationWizard(
  extContext: vscode.ExtensionContext,
  currentHostId?: string
): Promise<void> {
  const cfg = getConfig();
  const targets = await getTargetsWithCache(extContext, cfg.paths, cfg.customTargets, currentHostId);

  const items: PathWizardItem[] = targets.map((t) => {
    const manualPath = cfg.paths[t.id]?.trim();
    if (manualPath) {
      return {
        label: `$(pin) ${t.name}`,
        description: `已手动指定: ${manualPath}`,
        action: 'target',
        target: t,
        manualPath,
      };
    }
    if (t.detected) {
      return {
        label: `$(check) ${t.name}`,
        description: `自动探测: ${t.executable}`,
        action: 'target',
        target: t,
      };
    }
    return {
      label: `$(warning) ${t.name}`,
      description: '未探测到（点击手动选择可执行文件）',
      action: 'target',
      target: t,
    };
  });

  items.push(
    { label: '', kind: vscode.QuickPickItemKind.Separator, action: 'redetect' },
    {
      label: '$(sync) 重新探测本机 IDE 路径',
      description: '清除缓存并重新扫描 PATH 与安装目录',
      action: 'redetect',
    },
    {
      label: '$(gear) 打开 Settings 设置页',
      description: '在原生设置界面中查看或编辑 JSON',
      action: 'openSettings',
    }
  );

  const picked = await vscode.window.showQuickPick(items, {
    title: 'IDE Switcher: 查看与配置 IDE 路径',
    placeHolder: '查看当前自动探测状态，或选中某项手动指定可执行文件',
  });
  if (!picked) {
    return;
  }

  if (picked.action === 'openSettings') {
    await vscode.commands.executeCommand('workbench.action.openSettings', 'ideSwitcher');
    return;
  }

  if (picked.action === 'redetect') {
    clearDetectionCache();
    await extContext.globalState.update(DETECTED_CACHE_KEY, {});
    await openPathConfigurationWizard(extContext, currentHostId);
    return;
  }

  const target = picked.target;
  if (!target) {
    return;
  }

  if (picked.manualPath) {
    const choice = await vscode.window.showQuickPick(
      [
        { label: '$(folder-opened) 重新选择可执行文件', id: 'pick' },
        { label: '$(discard) 清除手动配置（恢复自动探测）', id: 'clear' },
      ],
      { placeHolder: `${target.name} 当前使用手动路径: ${picked.manualPath}` }
    );
    if (!choice) {
      return;
    }
    if (choice.id === 'clear') {
      await saveExecutableConfig(target.id, undefined);
      vscode.window.showInformationMessage(`已清除 ${target.name} 的手动路径，恢复自动探测。`);
      return;
    }
  }

  const saved = await selectAndSaveExecutable(target);
  if (saved) {
    vscode.window.showInformationMessage(`已保存 ${target.name} 路径: ${saved}`);
  }
}
