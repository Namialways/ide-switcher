import * as assert from 'assert';
import * as fs from 'fs';
import * as os from 'os';
import * as path from 'path';
import { test } from 'node:test';
import {
  consumeMatchingHandoff,
  matchNotebookCellLine,
  writeJumpHandoff,
} from '../handoff';
import { buildCleanEnv, buildLaunchSpec, LaunchCooldown, preferNativeExe, toOneBased } from '../launcher';
import { detectCurrentHostId, recommendJetBrainsTarget } from '../targetResolver';

test('toOneBased converts 0-based coordinates to 1-based safely', () => {
  assert.strictEqual(toOneBased(0), 1);
  assert.strictEqual(toOneBased(9), 10);
  assert.strictEqual(toOneBased(-3), 1);
  assert.strictEqual(toOneBased(undefined), 1);
});

test('buildLaunchSpec generates VS Code --goto arguments with project root and spaces/Chinese paths', () => {
  const spec = buildLaunchSpec('vscode', 'E:\\software\\Antigravity IDE\\Antigravity IDE.exe', {
    projectRoot: 'D:\\我的项目\\demo app',
    filePath: 'D:\\我的项目\\demo app\\src\\main.ts',
    zeroBasedLine: 14,
    zeroBasedColumn: 3,
    openProjectWithFile: true,
  });

  assert.strictEqual(spec.command, 'E:\\software\\Antigravity IDE\\Antigravity IDE.exe');
  assert.deepStrictEqual(spec.args, [
    'D:\\我的项目\\demo app',
    '--goto',
    'D:\\我的项目\\demo app\\src\\main.ts:15:4',
  ]);
  assert.strictEqual(spec.useShell, false);
});

test('buildLaunchSpec generates JetBrains --line/--column arguments with project root', () => {
  const spec = buildLaunchSpec('jetbrains', 'D:\\software\\IDEA\\bin\\idea64.exe', {
    projectRoot: 'D:\\work\\my-service',
    filePath: 'D:\\work\\my-service\\src\\App.java',
    zeroBasedLine: 0,
    zeroBasedColumn: 7,
    openProjectWithFile: true,
  });

  assert.strictEqual(spec.command, 'D:\\software\\IDEA\\bin\\idea64.exe');
  assert.deepStrictEqual(spec.args, [
    'D:\\work\\my-service',
    '--line',
    '1',
    '--column',
    '8',
    'D:\\work\\my-service\\src\\App.java',
  ]);
});

test('buildLaunchSpec degrades gracefully to project root when filePath is omitted', () => {
  const spec = buildLaunchSpec('jetbrains', 'D:\\software\\pycharm\\bin\\pycharm64.exe', {
    projectRoot: 'D:\\work\\py-app',
    openProjectWithFile: true,
  });

  assert.deepStrictEqual(spec.args, ['D:\\work\\py-app']);
});

test('buildLaunchSpec omits --line/--column for JetBrains when omitCliLineCol is true (Notebook handoff)', () => {
  const spec = buildLaunchSpec('jetbrains', 'D:\\software\\pycharm\\bin\\pycharm64.exe', {
    projectRoot: 'D:\\study\\python\\jupyter',
    filePath: 'D:\\study\\python\\jupyter\\2.2_Middleware.ipynb',
    zeroBasedLine: 0,
    zeroBasedColumn: 10,
    openProjectWithFile: true,
    omitCliLineCol: true,
  });

  assert.deepStrictEqual(spec.args, [
    'D:\\study\\python\\jupyter',
    'D:\\study\\python\\jupyter\\2.2_Middleware.ipynb',
  ]);
});

test('detectCurrentHostId identifies Antigravity, Cursor, VS Code, and WorkBuddy', () => {
  assert.strictEqual(detectCurrentHostId('Antigravity IDE'), 'antigravity');
  assert.strictEqual(detectCurrentHostId('Cursor'), 'cursor');
  assert.strictEqual(detectCurrentHostId('Visual Studio Code'), 'vscode');
  assert.strictEqual(detectCurrentHostId('WorkBuddy'), 'workbuddy');
});

test('recommendJetBrainsTarget infers IDEA, PyCharm, WebStorm, GoLand, and Android Studio', () => {
  assert.strictEqual(recommendJetBrainsTarget(undefined, 'D:\\a\\script.py'), 'pycharm');
  assert.strictEqual(recommendJetBrainsTarget(undefined, 'D:\\a\\Main.java'), 'idea');
  assert.strictEqual(recommendJetBrainsTarget(undefined, 'D:\\a\\main.go'), 'goland');
  assert.strictEqual(recommendJetBrainsTarget(undefined, 'D:\\a\\App.tsx'), 'webstorm');

  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'ide-switcher-test-'));
  try {
    fs.writeFileSync(path.join(tmpDir, 'pyproject.toml'), '[project]\nname="demo"\n');
    assert.strictEqual(recommendJetBrainsTarget(tmpDir, path.join(tmpDir, 'README.md')), 'pycharm');
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }

  const goDir = fs.mkdtempSync(path.join(os.tmpdir(), 'ide-switcher-go-'));
  try {
    fs.writeFileSync(path.join(goDir, 'go.mod'), 'module demo\n');
    assert.strictEqual(recommendJetBrainsTarget(goDir, path.join(goDir, 'README.md')), 'goland');
  } finally {
    fs.rmSync(goDir, { recursive: true, force: true });
  }

  const androidDir = fs.mkdtempSync(path.join(os.tmpdir(), 'ide-switcher-android-'));
  try {
    const manifestDir = path.join(androidDir, 'app', 'src', 'main');
    fs.mkdirSync(manifestDir, { recursive: true });
    fs.writeFileSync(path.join(manifestDir, 'AndroidManifest.xml'), '<manifest/>');
    assert.strictEqual(recommendJetBrainsTarget(androidDir, path.join(androidDir, 'MainActivity.kt')), 'androidstudio');
  } finally {
    fs.rmSync(androidDir, { recursive: true, force: true });
  }
});

test('preferNativeExe resolves extensionless POSIX script to native Cursor.exe on Windows', () => {
  if (process.platform !== 'win32') return;
  const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'ide-switcher-exe-'));
  try {
    const binDir = path.join(tmpDir, 'resources', 'app', 'bin');
    fs.mkdirSync(binDir, { recursive: true });
    const posixScript = path.join(binDir, 'cursor');
    const nativeExe = path.join(tmpDir, 'Cursor.exe');
    fs.writeFileSync(posixScript, '#!/usr/bin/env sh\n');
    fs.writeFileSync(nativeExe, '');

    assert.strictEqual(preferNativeExe(posixScript, ['Cursor.exe']), nativeExe);
  } finally {
    fs.rmSync(tmpDir, { recursive: true, force: true });
  }
});

test('LaunchCooldown throttles duplicate triggers within window but allows different file or target', () => {
  const cooldown = new LaunchCooldown(1500);
  assert.strictEqual(cooldown.shouldThrottle('idea', 'D:\\a.java', 1000), false);
  // 同一目标+同一文件在 1.5s 内拦截
  assert.strictEqual(cooldown.shouldThrottle('idea', 'D:\\a.java', 2000), true);
  // 换文件立即放行
  assert.strictEqual(cooldown.shouldThrottle('idea', 'D:\\b.java', 2000), false);
  // 换目标立即放行
  assert.strictEqual(cooldown.shouldThrottle('pycharm', 'D:\\a.java', 2000), false);
  // 超过 1.5s 后放行
  assert.strictEqual(cooldown.shouldThrottle('idea', 'D:\\a.java', 2600), false);
});

test('buildCleanEnv strips ELECTRON_RUN_AS_NODE and VSCODE_* host variables', () => {
  const cleaned = buildCleanEnv({
    PATH: 'C:\\Windows',
    ELECTRON_RUN_AS_NODE: '1',
    ELECTRON_NO_ATTACH_CONSOLE: '1',
    VSCODE_IPC_HOOK: '\\\\.\\pipe\\vscode-ipc',
    VSCODE_NLS_CONFIG: '{}',
    USERPROFILE: 'C:\\Users\\NAMI',
  });

  assert.strictEqual(cleaned.PATH, 'C:\\Windows');
  assert.strictEqual(cleaned.USERPROFILE, 'C:\\Users\\NAMI');
  assert.strictEqual('ELECTRON_RUN_AS_NODE' in cleaned, false);
  assert.strictEqual('ELECTRON_NO_ATTACH_CONSOLE' in cleaned, false);
  assert.strictEqual('VSCODE_IPC_HOOK' in cleaned, false);
  assert.strictEqual('VSCODE_NLS_CONFIG' in cleaned, false);
});

test('matchNotebookCellLine locates exact cell and line using context and relative position', () => {
  const cells = [
    ['from dotenv import load_dotenv', '', 'load_dotenv()'],
    ['# 第一处调用', 'result = agent.invoke({"input": "hi"})', 'print(result)'],
    ['# 第二处调用', 'result = agent.invoke({"input": "hi"})', 'return result'],
  ];

  // 两个 Cell 有完全相同的代码行，靠上下文精准命中第 3 个 Cell（index 2）的第 2 行（index 1）
  const match = matchNotebookCellLine(cells, {
    filePath: 'D:\\study\\第3章\\2.1_Runtime.ipynb',
    line: 8,
    column: 9,
    totalLines: 10,
    lineText: 'result = agent.invoke({"input": "hi"})',
    prevLine: '# 第二处调用',
    nextLine: 'return result',
    timestamp: Date.now(),
  });

  assert.deepStrictEqual(match, {
    cellIndex: 2,
    lineInCell: 1,
    column: 9,
  });
});

test('writeJumpHandoff and consumeMatchingHandoff match normalized paths, delete once consumed, and expire after TTL', () => {
  const tmpFile = path.join(os.tmpdir(), `ide-switcher-test-handoff-${Date.now()}.json`);
  try {
    const now = 1_700_000_000_000;
    const crossPlatformPath = path.join(os.tmpdir(), 'ide-switcher-study', '第3章-LangChain高级', '2.1_Runtime.ipynb');
    const relativeLikePath = path.join(os.tmpdir(), 'ide-switcher-study', '.', '第3章-LangChain高级', '2.1_Runtime.ipynb');

    writeJumpHandoff(
      {
        filePath: crossPlatformPath,
        line: 12,
        column: 4,
        totalLines: 100,
        lineText: 'load_dotenv()',
        prevLine: '',
        nextLine: '',
        timestamp: now,
      },
      tmpFile
    );

    const consumed = consumeMatchingHandoff(relativeLikePath, now + 1000, tmpFile);
    assert.ok(consumed);
    assert.strictEqual(consumed.lineText, 'load_dotenv()');
    assert.strictEqual(fs.existsSync(tmpFile), false);

    // Windows 下额外验证盘符大小写 + 正反斜杠归一化
    if (process.platform === 'win32') {
      writeJumpHandoff(
        {
          filePath: 'D:\\study\\python\\第3章-LangChain高级\\2.1_Runtime.ipynb',
          line: 12,
          column: 4,
          totalLines: 100,
          lineText: 'load_dotenv()',
          prevLine: '',
          nextLine: '',
          timestamp: now,
        },
        tmpFile
      );
      const winConsumed = consumeMatchingHandoff(
        'd:/study/python/第3章-LangChain高级/2.1_Runtime.ipynb',
        now + 1000,
        tmpFile
      );
      assert.ok(winConsumed);
      assert.strictEqual(fs.existsSync(tmpFile), false);
    }

    // 冷启动 15 秒内仍应有效；超过 45 秒 TTL 应返回 undefined 并自动清理
    writeJumpHandoff(
      {
        filePath: crossPlatformPath,
        line: 1,
        column: 0,
        totalLines: 10,
        lineText: 'x = 1',
        prevLine: '',
        nextLine: '',
        timestamp: now,
      },
      tmpFile
    );
    const coldStartHit = consumeMatchingHandoff(crossPlatformPath, now + 15_000, tmpFile);
    assert.ok(coldStartHit);

    writeJumpHandoff(
      {
        filePath: crossPlatformPath,
        line: 1,
        column: 0,
        totalLines: 10,
        lineText: 'x = 1',
        prevLine: '',
        nextLine: '',
        timestamp: now,
      },
      tmpFile
    );
    const expired = consumeMatchingHandoff(crossPlatformPath, now + 50_000, tmpFile);
    assert.strictEqual(expired, undefined);
    assert.strictEqual(fs.existsSync(tmpFile), false);
  } finally {
    if (fs.existsSync(tmpFile)) {
      fs.unlinkSync(tmpFile);
    }
  }
});
