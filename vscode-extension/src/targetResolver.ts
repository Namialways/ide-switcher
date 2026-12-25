import { execFile } from 'child_process';
import * as fs from 'fs';
import * as os from 'os';
import * as path from 'path';
import { promisify } from 'util';
import { BUILTIN_TARGETS, IdeTargetConfig } from './types';
import { preferNativeExe } from './launcher';

const execFileAsync = promisify(execFile);

interface RegistryEntry {
  displayName: string;
  installLocation: string;
  displayIcon: string;
}

let cachedRegistryPromise: Promise<RegistryEntry[]> | null = null;
const notFoundSessionCache = new Set<string>();

/**
 * 清除注册表与会话内负缓存（便于测试或配置变更后刷新）。
 */
export function clearDetectionCache(): void {
  cachedRegistryPromise = null;
  notFoundSessionCache.clear();
}

/**
 * 根据当前宿主编辑器名称推断自身 ID，避免在“选择目标”或“默认推荐”里自己跳自己。
 */
export function detectCurrentHostId(appName: string): string | undefined {
  const lower = appName.toLowerCase();
  if (lower.includes('antigravity')) {
    return 'antigravity';
  }
  if (lower.includes('cursor')) {
    return 'cursor';
  }
  if (lower.includes('workbuddy')) {
    return 'workbuddy';
  }
  if (lower.includes('visual studio code') || lower === 'code') {
    return 'vscode';
  }
  return undefined;
}

export type JetBrainsTargetId = 'idea' | 'pycharm' | 'webstorm' | 'goland' | 'androidstudio';

function isAndroidProject(projectRoot: string): boolean {
  if (fs.existsSync(path.join(projectRoot, 'app', 'src', 'main', 'AndroidManifest.xml'))) {
    return true;
  }
  if (fs.existsSync(path.join(projectRoot, 'AndroidManifest.xml'))) {
    return true;
  }
  return false;
}

/**
 * 根据当前文件扩展名与项目根目录特征文件，智能推荐 JetBrains IDE。
 */
export function recommendJetBrainsTarget(projectRoot?: string, activeFilePath?: string): JetBrainsTargetId {
  // 1. Android 工程特征优先（Android 工程通常也含 .kt/.java/build.gradle）
  if (projectRoot && fs.existsSync(projectRoot) && isAndroidProject(projectRoot)) {
    return 'androidstudio';
  }

  // 2. 优先参考当前打开的文件扩展名
  if (activeFilePath) {
    const ext = path.extname(activeFilePath).toLowerCase();
    if (ext === '.py' || ext === '.pyi' || ext === '.ipynb') {
      return 'pycharm';
    }
    if (ext === '.go') {
      return 'goland';
    }
    if (ext === '.ts' || ext === '.tsx' || ext === '.js' || ext === '.jsx' || ext === '.vue' || ext === '.svelte') {
      return 'webstorm';
    }
    if (ext === '.java' || ext === '.kt' || ext === '.kts' || ext === '.groovy' || ext === '.scala') {
      return 'idea';
    }
  }

  // 3. 检查工作区根目录标志文件
  if (projectRoot && fs.existsSync(projectRoot)) {
    const goMarkers = ['go.mod', 'go.work'];
    if (goMarkers.some((m) => fs.existsSync(path.join(projectRoot, m)))) {
      return 'goland';
    }
    const javaMarkers = ['pom.xml', 'build.gradle', 'build.gradle.kts', 'settings.gradle', 'settings.gradle.kts'];
    if (javaMarkers.some((m) => fs.existsSync(path.join(projectRoot, m)))) {
      return 'idea';
    }
    const pythonMarkers = ['pyproject.toml', 'requirements.txt', 'setup.py', 'Pipfile', 'poetry.lock', 'uv.lock'];
    if (pythonMarkers.some((m) => fs.existsSync(path.join(projectRoot, m)))) {
      return 'pycharm';
    }
    if (fs.existsSync(path.join(projectRoot, 'package.json'))) {
      return 'webstorm';
    }
  }

  return 'idea';
}

async function findInPath(commandName: string): Promise<string | undefined> {
  try {
    const finder = process.platform === 'win32' ? 'where.exe' : 'which';
    const { stdout } = await execFileAsync(finder, [commandName], {
      encoding: 'utf8',
      windowsHide: true,
      timeout: 3000,
    });
    const lines = stdout
      .split(/\r?\n/)
      .map((s) => s.trim())
      .filter((s) => s.length > 0 && fs.existsSync(s));
    if (process.platform === 'win32') {
      // Windows 下 where.exe 会先返回无后缀 POSIX 脚本（如 bin\cursor），优先挑 .exe/.cmd/.bat
      const rank = (p: string) => {
        const l = p.toLowerCase();
        if (l.endsWith('.exe')) return 0;
        if (l.endsWith('.cmd')) return 1;
        if (l.endsWith('.bat')) return 2;
        return 99;
      };
      const valid = lines.filter((p) => rank(p) < 99).sort((a, b) => rank(a) - rank(b));
      return valid[0];
    }
    return lines[0];
  } catch {
    return undefined;
  }
}

function stripIconPath(raw: string): string {
  const trimmed = raw.trim().replace(/^"/, '');
  // DisplayIcon 常带有 ",0" 后缀
  const noIndex = trimmed.replace(/,\s*-?\d+$/, '').replace(/"$/, '');
  return noIndex;
}

function loadWindowsUninstallRegistry(): Promise<RegistryEntry[]> {
  if (process.platform !== 'win32') {
    return Promise.resolve([]);
  }
  if (cachedRegistryPromise !== null) {
    return cachedRegistryPromise;
  }

  const psScript = [
    '$paths = @(',
    '  "HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\*",',
    '  "HKLM:\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\*",',
    '  "HKLM:\\Software\\WOW6432Node\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\*"',
    ')',
    'Get-ItemProperty $paths -ErrorAction SilentlyContinue |',
    '  Where-Object { $_.DisplayName -match "Antigravity|Cursor|IntelliJ|PyCharm|WebStorm|GoLand|Android Studio|Visual Studio Code|WorkBuddy" } |',
    '  Select-Object DisplayName, InstallLocation, DisplayIcon |',
    '  ConvertTo-Json -Compress',
  ].join('\n');

  cachedRegistryPromise = execFileAsync(
    'powershell.exe',
    ['-NoProfile', '-NonInteractive', '-Command', psScript],
    {
      encoding: 'utf8',
      windowsHide: true,
      timeout: 6000,
    }
  )
    .then(({ stdout }) => {
      const out = stdout.trim();
      if (!out) {
        return [];
      }
      const parsed = JSON.parse(out);
      const list = Array.isArray(parsed) ? parsed : [parsed];
      return list.map((item) => ({
        displayName: String(item.DisplayName ?? ''),
        installLocation: String(item.InstallLocation ?? ''),
        displayIcon: String(item.DisplayIcon ?? ''),
      }));
    })
    .catch(() => []);

  return cachedRegistryPromise;
}

async function findInWindowsRegistry(matchers: RegExp[], exeNames: string[]): Promise<string | undefined> {
  const entries = await loadWindowsUninstallRegistry();
  for (const entry of entries) {
    if (!matchers.some((rx) => rx.test(entry.displayName))) {
      continue;
    }

    if (entry.displayIcon) {
      const iconExe = stripIconPath(entry.displayIcon);
      if (iconExe.toLowerCase().endsWith('.exe') && fs.existsSync(iconExe)) {
        return iconExe;
      }
    }

    if (entry.installLocation && fs.existsSync(entry.installLocation)) {
      for (const exe of exeNames) {
        const direct = path.join(entry.installLocation, exe);
        if (fs.existsSync(direct)) {
          return direct;
        }
        const inBin = path.join(entry.installLocation, 'bin', exe);
        if (fs.existsSync(inBin)) {
          return inBin;
        }
      }
    }
  }
  return undefined;
}

function findInJetBrainsToolbox(meta: (typeof BUILTIN_TARGETS)[number]): string | undefined {
  if (meta.kind !== 'jetbrains') {
    return undefined;
  }

  if (process.platform === 'win32') {
    const localAppData = process.env.LOCALAPPDATA || path.join(os.homedir(), 'AppData', 'Local');

    // 1. Toolbox 2.x 默认安装目录：%LOCALAPPDATA%\Programs\<IDE>\bin\*.exe
    for (const dirName of meta.toolboxDirNames ?? []) {
      const binDir = path.join(localAppData, 'Programs', dirName, 'bin');
      for (const exe of meta.exeNames) {
        const candidate = path.join(binDir, exe);
        if (fs.existsSync(candidate)) {
          return candidate;
        }
      }
    }

    // 2. Toolbox scripts 目录：%LOCALAPPDATA%\JetBrains\Toolbox\scripts
    const scriptsDir = path.join(localAppData, 'JetBrains', 'Toolbox', 'scripts');
    if (fs.existsSync(scriptsDir)) {
      for (const cmd of meta.pathCommands) {
        for (const ext of ['.cmd', '.bat', '.exe']) {
          const candidate = path.join(scriptsDir, `${cmd}${ext}`);
          if (fs.existsSync(candidate)) {
            return candidate;
          }
        }
      }
    }

    // 3. Toolbox 1.x 目录结构：%LOCALAPPDATA%\JetBrains\Toolbox\apps\<IDE>\ch-*\*\bin\*.exe
    const appsDir = path.join(localAppData, 'JetBrains', 'Toolbox', 'apps');
    if (fs.existsSync(appsDir)) {
      for (const dirName of meta.toolboxDirNames ?? []) {
        const ideRoot = path.join(appsDir, dirName);
        if (!fs.existsSync(ideRoot)) continue;
        try {
          const channels = fs.readdirSync(ideRoot).filter((d) => d.startsWith('ch-'));
          for (const ch of channels) {
            const chPath = path.join(ideRoot, ch);
            const builds = fs.readdirSync(chPath).sort().reverse();
            for (const b of builds) {
              for (const exe of meta.exeNames) {
                const candidate = path.join(chPath, b, 'bin', exe);
                if (fs.existsSync(candidate)) {
                  return candidate;
                }
              }
            }
          }
        } catch {
          // 忽略无权限目录
        }
      }
    }
    return undefined;
  }

  if (process.platform === 'darwin') {
    const tbAppsDir = path.join(os.homedir(), 'Applications', 'JetBrains Toolbox');
    for (const appName of meta.macAppNames ?? []) {
      const macOsDir = path.join(tbAppsDir, appName, 'Contents', 'MacOS');
      for (const cmd of meta.pathCommands) {
        const candidate = path.join(macOsDir, cmd);
        if (fs.existsSync(candidate)) {
          return candidate;
        }
      }
    }
    return undefined;
  }

  // Linux Toolbox scripts
  const linuxScriptsDir = path.join(os.homedir(), '.local', 'share', 'JetBrains', 'Toolbox', 'scripts');
  if (fs.existsSync(linuxScriptsDir)) {
    for (const cmd of meta.pathCommands) {
      const candidate = path.join(linuxScriptsDir, cmd);
      if (fs.existsSync(candidate)) {
        return candidate;
      }
    }
  }
  return undefined;
}

/**
 * 五级路径探测（含持久化缓存加速）：
 * 1. 用户配置路径
 * 2. 持久化探测缓存（校验文件仍存在，1ms 命中；失效自动跳过重探）
 * 3. PATH 环境变量
 * 4. Windows 注册表 Uninstall 项
 * 5. JetBrains Toolbox / 常见目录
 */
export async function resolveBuiltinExecutable(
  targetId: string,
  configuredPaths: Record<string, string>,
  persistedCache?: Record<string, string>,
  onDetected?: (targetId: string, detectedPath: string) => void
): Promise<string | undefined> {
  const meta = BUILTIN_TARGETS.find((t) => t.id === targetId);
  if (!meta) {
    return undefined;
  }

  // 1. 用户手动配置
  const configured = configuredPaths[targetId]?.trim();
  if (configured) {
    notFoundSessionCache.delete(targetId);
    return preferNativeExe(configured, meta.exeNames);
  }

  // 2. 持久化探测缓存（升级换目录导致文件不存在时自动失效回退）
  const cached = persistedCache?.[targetId]?.trim();
  if (cached && fs.existsSync(cached)) {
    notFoundSessionCache.delete(targetId);
    return preferNativeExe(cached, meta.exeNames);
  }

  // 2.5 会话内负缓存：本机未安装的 IDE 不再重复拉起 where.exe / powershell.exe
  if (notFoundSessionCache.has(targetId)) {
    return undefined;
  }

  const remember = (found: string): string => {
    const native = preferNativeExe(found, meta.exeNames);
    notFoundSessionCache.delete(targetId);
    onDetected?.(targetId, native);
    return native;
  };

  // 3. PATH 环境变量
  for (const cmd of meta.pathCommands) {
    const found = await findInPath(cmd);
    if (found) {
      return remember(found);
    }
  }

  // 4. Windows 注册表探测（可精准识别安装在 D:/E: 盘且未加 PATH 的 IDE）
  const fromReg = await findInWindowsRegistry(meta.registryMatchers, meta.exeNames);
  if (fromReg) {
    return remember(fromReg);
  }

  // 5. JetBrains Toolbox (Windows / macOS / Linux)
  const fromToolbox = findInJetBrainsToolbox(meta);
  if (fromToolbox) {
    return remember(fromToolbox);
  }

  // 6. macOS 常见目录兜底
  if (process.platform === 'darwin') {
    const macAppMap: Record<string, string[]> = {
      idea: ['/Applications/IntelliJ IDEA.app/Contents/MacOS/idea', '/Applications/IntelliJ IDEA CE.app/Contents/MacOS/idea'],
      pycharm: ['/Applications/PyCharm.app/Contents/MacOS/pycharm', '/Applications/PyCharm CE.app/Contents/MacOS/pycharm'],
      webstorm: ['/Applications/WebStorm.app/Contents/MacOS/webstorm'],
      goland: ['/Applications/GoLand.app/Contents/MacOS/goland'],
      androidstudio: ['/Applications/Android Studio.app/Contents/MacOS/studio'],
      antigravity: ['/Applications/Antigravity IDE.app/Contents/Resources/app/bin/antigravity', '/Applications/Antigravity.app/Contents/Resources/app/bin/antigravity'],
      cursor: ['/Applications/Cursor.app/Contents/Resources/app/bin/cursor'],
      vscode: ['/Applications/Visual Studio Code.app/Contents/Resources/app/bin/code'],
      workbuddy: ['/Applications/WorkBuddy.app/Contents/Resources/app/bin/workbuddy', '/Applications/WorkBuddy.app/Contents/MacOS/WorkBuddy'],
    };
    for (const macPath of macAppMap[targetId] ?? []) {
      if (fs.existsSync(macPath)) {
        return remember(macPath);
      }
    }
  }

  // 7. Windows LocalAppData\Programs / Program Files 兜底
  if (process.platform === 'win32') {
    const local = process.env.LOCALAPPDATA || path.join(os.homedir(), 'AppData', 'Local');
    const progFiles = process.env.ProgramFiles || 'C:\\Program Files';
    const fallbackDirs: Record<string, string[]> = {
      antigravity: [path.join(local, 'Programs', 'Antigravity IDE', 'Antigravity IDE.exe')],
      cursor: [path.join(local, 'Programs', 'cursor', 'Cursor.exe')],
      vscode: [path.join(local, 'Programs', 'Microsoft VS Code', 'Code.exe')],
      workbuddy: [path.join(local, 'Programs', 'WorkBuddy', 'WorkBuddy.exe')],
      androidstudio: [path.join(progFiles, 'Android', 'Android Studio', 'bin', 'studio64.exe')],
    };
    for (const candidate of fallbackDirs[targetId] ?? []) {
      if (fs.existsSync(candidate)) {
        return remember(candidate);
      }
    }
  }

  notFoundSessionCache.add(targetId);
  return undefined;
}

/**
 * 按需解析单个目标 IDE（用于一键跳转，避免扫描其他无关 IDE）。
 */
export async function resolveSingleTarget(
  targetId: string,
  configuredPaths: Record<string, string>,
  customTargets: IdeTargetConfig[],
  currentHostId?: string,
  persistedCache?: Record<string, string>,
  onDetected?: (targetId: string, detectedPath: string) => void
): Promise<(IdeTargetConfig & { detected: boolean }) | undefined> {
  if (targetId === currentHostId) {
    return undefined;
  }

  const custom = customTargets.find((c) => c.id === targetId && c.name && c.executable);
  if (custom) {
    return { ...custom, detected: true };
  }

  const meta = BUILTIN_TARGETS.find((t) => t.id === targetId);
  if (!meta) {
    return undefined;
  }

  const exe = (await resolveBuiltinExecutable(meta.id, configuredPaths, persistedCache, onDetected)) ?? '';
  return {
    id: meta.id,
    name: meta.name,
    kind: meta.kind,
    executable: exe,
    detected: exe.length > 0,
  };
}

/**
 * 汇总所有可用目标 IDE（内置 + 自定义），并排除当前宿主编辑器自身。
 */
export async function resolveAllTargets(
  configuredPaths: Record<string, string>,
  customTargets: IdeTargetConfig[],
  currentHostId?: string,
  persistedCache?: Record<string, string>,
  onDetected?: (targetId: string, detectedPath: string) => void
): Promise<Array<IdeTargetConfig & { detected: boolean }>> {
  const builtinMetas = BUILTIN_TARGETS.filter((m) => m.id !== currentHostId);
  const builtinResults = await Promise.all(
    builtinMetas.map(async (meta) => {
      const exe = (await resolveBuiltinExecutable(meta.id, configuredPaths, persistedCache, onDetected)) ?? '';
      return {
        id: meta.id,
        name: meta.name,
        kind: meta.kind,
        executable: exe,
        detected: exe.length > 0,
      };
    })
  );

  const customResults = customTargets
    .filter((custom) => Boolean(custom.id && custom.name && custom.executable))
    .map((custom) => ({ ...custom, detected: true }));

  return [...builtinResults, ...customResults];
}
