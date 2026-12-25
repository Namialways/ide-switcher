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
  toolboxDirNames?: string[];
  macAppNames?: string[];
}> = [
  {
    id: 'idea',
    name: 'IntelliJ IDEA',
    kind: 'jetbrains',
    pathCommands: ['idea64', 'idea'],
    registryMatchers: [/IntelliJ IDEA/i],
    exeNames: ['idea64.exe', 'idea.exe'],
    toolboxDirNames: ['IntelliJ IDEA Ultimate', 'IntelliJ IDEA Community Edition', 'IntelliJ IDEA', 'IDEA-U', 'IDEA-C'],
    macAppNames: ['IntelliJ IDEA.app', 'IntelliJ IDEA Ultimate.app', 'IntelliJ IDEA CE.app'],
  },
  {
    id: 'pycharm',
    name: 'PyCharm',
    kind: 'jetbrains',
    pathCommands: ['pycharm64', 'pycharm'],
    registryMatchers: [/PyCharm/i],
    exeNames: ['pycharm64.exe', 'pycharm.exe'],
    toolboxDirNames: ['PyCharm Professional', 'PyCharm Community Edition', 'PyCharm', 'PyCharm-P', 'PyCharm-C'],
    macAppNames: ['PyCharm.app', 'PyCharm Professional Edition.app', 'PyCharm CE.app'],
  },
  {
    id: 'webstorm',
    name: 'WebStorm',
    kind: 'jetbrains',
    pathCommands: ['webstorm64', 'webstorm'],
    registryMatchers: [/WebStorm/i],
    exeNames: ['webstorm64.exe', 'webstorm.exe'],
    toolboxDirNames: ['WebStorm'],
    macAppNames: ['WebStorm.app'],
  },
  {
    id: 'goland',
    name: 'GoLand',
    kind: 'jetbrains',
    pathCommands: ['goland64', 'goland'],
    registryMatchers: [/GoLand/i],
    exeNames: ['goland64.exe', 'goland.exe'],
    toolboxDirNames: ['GoLand'],
    macAppNames: ['GoLand.app'],
  },
  {
    id: 'androidstudio',
    name: 'Android Studio',
    kind: 'jetbrains',
    pathCommands: ['studio64', 'studio'],
    registryMatchers: [/Android Studio/i],
    exeNames: ['studio64.exe', 'studio.exe'],
    toolboxDirNames: ['Android Studio'],
    macAppNames: ['Android Studio.app'],
  },
  {
    id: 'antigravity',
    name: 'Antigravity IDE',
    kind: 'vscode',
    pathCommands: ['antigravity-ide', 'antigravity'],
    registryMatchers: [/Antigravity IDE/i],
    exeNames: ['Antigravity IDE.exe', 'Antigravity.exe'],
    macAppNames: ['Antigravity IDE.app', 'Antigravity.app'],
  },
  {
    id: 'cursor',
    name: 'Cursor',
    kind: 'vscode',
    pathCommands: ['cursor'],
    registryMatchers: [/^Cursor\b/i],
    exeNames: ['Cursor.exe'],
    macAppNames: ['Cursor.app'],
  },
  {
    id: 'vscode',
    name: 'VS Code',
    kind: 'vscode',
    pathCommands: ['code'],
    registryMatchers: [/Visual Studio Code/i],
    exeNames: ['Code.exe'],
    macAppNames: ['Visual Studio Code.app'],
  },
  {
    id: 'workbuddy',
    name: 'WorkBuddy',
    kind: 'vscode',
    pathCommands: ['workbuddy'],
    registryMatchers: [/WorkBuddy/i],
    exeNames: ['WorkBuddy.exe'],
    macAppNames: ['WorkBuddy.app'],
  },
];
