export type IdeKind = 'jetbrains' | 'vscode';

export interface IdeTargetConfig {
  id: string;
  name: string;
  kind: IdeKind;
  executable: string;
}

export interface JumpContext {
  projectRoot?: string;
  filePath?: string;
  /** 0-based line from VS Code API */
  zeroBasedLine?: number;
  /** 0-based column from VS Code API */
  zeroBasedColumn?: number;
  openProjectWithFile: boolean;
  /** Notebook 单元格跳 JetBrains 时省略错误的 Cell 内 --line/--column，交由 JumpHandoff 精准定位 */
  omitCliLineCol?: boolean;
}

export interface LaunchSpec {
  command: string;
  args: string[];
  useShell: boolean;
}

export const BUILTIN_TARGETS: ReadonlyArray<{
  id: string;
  name: string;
  kind: IdeKind;
  pathCommands: string[];
  registryMatchers: RegExp[];
  exeNames: string[];
}> = [
  {
    id: 'idea',
    name: 'IntelliJ IDEA',
    kind: 'jetbrains',
    pathCommands: ['idea64', 'idea'],
    registryMatchers: [/IntelliJ IDEA/i],
    exeNames: ['idea64.exe', 'idea.exe'],
  },
  {
    id: 'pycharm',
    name: 'PyCharm',
    kind: 'jetbrains',
    pathCommands: ['pycharm64', 'pycharm'],
    registryMatchers: [/PyCharm/i],
    exeNames: ['pycharm64.exe', 'pycharm.exe'],
  },
  {
    id: 'antigravity',
    name: 'Antigravity IDE',
    kind: 'vscode',
    pathCommands: ['antigravity-ide', 'antigravity'],
    registryMatchers: [/Antigravity IDE/i],
    exeNames: ['Antigravity IDE.exe', 'Antigravity.exe'],
  },
  {
    id: 'cursor',
    name: 'Cursor',
    kind: 'vscode',
    pathCommands: ['cursor'],
    registryMatchers: [/^Cursor\b/i],
    exeNames: ['Cursor.exe'],
  },
  {
    id: 'vscode',
    name: 'VS Code',
    kind: 'vscode',
    pathCommands: ['code'],
    registryMatchers: [/Visual Studio Code/i],
    exeNames: ['Code.exe'],
  },
];
