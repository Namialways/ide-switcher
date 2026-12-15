import { spawn } from 'child_process';
import * as fs from 'fs';
import * as path from 'path';
import { IdeKind, JumpContext, LaunchSpec } from './types';

/**
 * 将 0-based 编辑器坐标转换为 1-based CLI 坐标，最小值为 1。
 */
export function toOneBased(zeroBased?: number): number {
  if (typeof zeroBased !== 'number' || Number.isNaN(zeroBased) || zeroBased < 0) {
    return 1;
  }
  return Math.floor(zeroBased) + 1;
}

/**
 * 若传入的是 Windows 下的非 .exe 脚本（.cmd/.bat 或无后缀 POSIX shell 包装脚本），
 * 尝试解析到同级或上级的真实 .exe，避免 error=193、黑框闪烁与特殊字符转义问题。
 */
export function preferNativeExe(executablePath: string, exeCandidates: string[] = []): string {
  if (process.platform !== 'win32') {
    return executablePath;
  }

  const lower = executablePath.toLowerCase();
  if (lower.endsWith('.exe')) {
    return executablePath;
  }

  const dir = path.dirname(executablePath);
  const baseName = path.basename(executablePath, path.extname(executablePath));

  // 1. JetBrains bin 目录：pycharm.bat -> pycharm64.exe / idea.bat -> idea64.exe
  const sameDirCandidates = [
    ...exeCandidates,
    `${baseName}64.exe`,
    `${baseName}.exe`,
  ];
  for (const candidate of sameDirCandidates) {
    const full = path.join(dir, candidate);
    if (fs.existsSync(full)) {
      return full;
    }
  }

  // 2. VS Code / Cursor / Antigravity 结构：
  //    .../resources/app/bin/cursor(.cmd) -> .../Cursor.exe
  //    .../bin/code(.cmd) -> .../Code.exe
  const parentDirs = [
    path.resolve(dir, '..'),
    path.resolve(dir, '..', '..', '..'),
  ];
  for (const parent of parentDirs) {
    for (const candidate of sameDirCandidates) {
      const full = path.join(parent, candidate);
      if (fs.existsSync(full)) {
        return full;
      }
    }
  }

  // 3. 若传入无后缀 POSIX 脚本且同目录有 .cmd/.bat，退而使用 .cmd/.bat
  if (!lower.endsWith('.cmd') && !lower.endsWith('.bat')) {
    for (const ext of ['.cmd', '.bat']) {
      const batch = path.join(dir, `${baseName}${ext}`);
      if (fs.existsSync(batch)) {
        return batch;
      }
    }
  }

  return executablePath;
}

/**
 * 构造不同 IDE 风格的启动命令与参数数组。
 */
export function buildLaunchSpec(
  kind: IdeKind,
  executable: string,
  context: JumpContext,
  exeCandidates: string[] = []
): LaunchSpec {
  const resolvedExe = preferNativeExe(executable, exeCandidates);
  const args: string[] = [];

  if (kind === 'vscode') {
    if (context.openProjectWithFile && context.projectRoot) {
      args.push(context.projectRoot);
    }
    if (context.filePath) {
      const line = toOneBased(context.zeroBasedLine);
      const col = toOneBased(context.zeroBasedColumn);
      args.push('--goto', `${context.filePath}:${line}:${col}`);
    } else if (!context.openProjectWithFile && context.projectRoot) {
      args.push(context.projectRoot);
    }
  } else {
    // JetBrains CLI: [projectRoot] [--line L --column C] filePath
    if (context.openProjectWithFile && context.projectRoot) {
      args.push(context.projectRoot);
    }
    if (context.filePath) {
      if (context.omitCliLineCol) {
        args.push(context.filePath);
      } else {
        const line = toOneBased(context.zeroBasedLine);
        const col = toOneBased(context.zeroBasedColumn);
        args.push('--line', String(line), '--column', String(col), context.filePath);
      }
    } else if (!context.openProjectWithFile && context.projectRoot) {
      args.push(context.projectRoot);
    }
  }

  const lower = resolvedExe.toLowerCase();
  const isBatch = process.platform === 'win32' && (lower.endsWith('.cmd') || lower.endsWith('.bat'));

  if (isBatch) {
    // 兜底：若确实只有 .cmd/.bat，显式通过 cmd.exe /d /c 并隐藏窗口
    return {
      command: process.env.ComSpec || 'cmd.exe',
      args: ['/d', '/c', resolvedExe, ...args],
      useShell: false,
    };
  }

  return {
    command: resolvedExe,
    args,
    useShell: false,
  };
}

/**
 * 短时间防连按冷却锁：仅在 cooldownMs 内拦截“同一目标 IDE + 同一文件/项目”的重复触发，
 * 换文件或换目标 IDE 会立即放行。
 */
export class LaunchCooldown {
  private readonly lastTriggeredAt = new Map<string, number>();

  constructor(private readonly cooldownMs = 1500) {}

  shouldThrottle(targetId: string, resourceKey: string, now = Date.now()): boolean {
    if (this.lastTriggeredAt.size > 64) {
      for (const [k, ts] of this.lastTriggeredAt) {
        if (now - ts >= this.cooldownMs) {
          this.lastTriggeredAt.delete(k);
        }
      }
    }
    const key = `${targetId}::${resourceKey}`;
    const prev = this.lastTriggeredAt.get(key);
    if (prev !== undefined && now - prev < this.cooldownMs) {
      return true;
    }
    this.lastTriggeredAt.set(key, now);
    return false;
  }
}

/**
 * 清理宿主 Electron / VS Code 扩展进程注入的环境变量（最关键：ELECTRON_RUN_AS_NODE=1）。
 * 否则在 Cursor / VS Code / Antigravity 之间互跳时，目标 Electron .exe 会把自己当成 Node.js 运行并静默退出。
 */
export function buildCleanEnv(sourceEnv: NodeJS.ProcessEnv = process.env): NodeJS.ProcessEnv {
  const clean: NodeJS.ProcessEnv = {};
  for (const [key, value] of Object.entries(sourceEnv)) {
    if (value === undefined) {
      continue;
    }
    const upper = key.toUpperCase();
    if (
      upper === 'ELECTRON_RUN_AS_NODE' ||
      upper === 'ELECTRON_NO_ATTACH_CONSOLE' ||
      upper.startsWith('VSCODE_')
    ) {
      continue;
    }
    clean[key] = value;
  }
  return clean;
}

/**
 * 无黑框、分离进程启动目标 IDE。
 */
export function launchIde(spec: LaunchSpec): Promise<void> {
  return new Promise((resolve, reject) => {
    try {
      const child = spawn(spec.command, spec.args, {
        detached: true,
        stdio: 'ignore',
        windowsHide: true,
        shell: spec.useShell,
        env: buildCleanEnv(process.env),
      });

      child.once('error', (err) => {
        reject(err);
      });

      child.once('spawn', () => {
        child.unref();
        resolve();
      });
    } catch (err) {
      reject(err);
    }
  });
}
