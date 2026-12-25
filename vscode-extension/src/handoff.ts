import * as fs from 'fs';
import * as os from 'os';
import * as path from 'path';

export interface JumpHandoffPayload {
  filePath: string;
  /** 0-based line index in source editor */
  line: number;
  /** 0-based column index in source editor */
  column: number;
  /** Total line count in source editor document (for relative-position disambiguation) */
  totalLines: number;
  lineText: string;
  prevLine: string;
  nextLine: string;
  timestamp: number;
}

export interface CellMatchResult {
  cellIndex: number;
  lineInCell: number;
  column: number;
}

export const HANDOFF_FILE_NAME = 'ide-switcher-handoff.json';
/** 45 秒有效期：覆盖冷启动目标 IDE 并加载 Notebook/项目的耗时（精确匹配路径且消费即删） */
export const HANDOFF_TTL_MS = 45_000;

export function getHandoffFilePath(): string {
  return path.join(os.tmpdir(), HANDOFF_FILE_NAME);
}

/**
 * 跨平台规范化文件路径用于比对（Windows 忽略盘符大小写与正反斜杠差异）。
 */
export function normalizePathForCompare(p: string): string {
  const resolved = path.resolve(p).replace(/\\/g, '/');
  return process.platform === 'win32' ? resolved.toLowerCase() : resolved;
}

/**
 * 写入通用跳转握手文件（供对端 IDE 消费，45 秒内有效）。
 */
export function writeJumpHandoff(
  payload: JumpHandoffPayload,
  handoffFile = getHandoffFilePath()
): void {
  try {
    fs.writeFileSync(handoffFile, JSON.stringify(payload), 'utf8');
  } catch {
    // 握手文件写入失败不影响主 CLI 跳转流程
  }
}

/**
 * 读取并按条件消费握手文件：仅当文件存在、未过期且路径匹配时返回并立即删除。
 */
export function consumeMatchingHandoff(
  targetFilePath: string,
  now = Date.now(),
  handoffFile = getHandoffFilePath()
): JumpHandoffPayload | undefined {
  if (!fs.existsSync(handoffFile)) {
    return undefined;
  }

  try {
    const raw = fs.readFileSync(handoffFile, 'utf8');
    const data = JSON.parse(raw) as Partial<JumpHandoffPayload>;
    if (!data || typeof data.filePath !== 'string' || typeof data.timestamp !== 'number') {
      safeUnlink(handoffFile);
      return undefined;
    }

    // 超时自动清理
    if (now - data.timestamp > HANDOFF_TTL_MS || now - data.timestamp < -HANDOFF_TTL_MS) {
      safeUnlink(handoffFile);
      return undefined;
    }

    if (normalizePathForCompare(data.filePath) !== normalizePathForCompare(targetFilePath)) {
      return undefined;
    }

    safeUnlink(handoffFile);
    return {
      filePath: data.filePath,
      line: typeof data.line === 'number' ? data.line : 0,
      column: typeof data.column === 'number' ? data.column : 0,
      totalLines: typeof data.totalLines === 'number' && data.totalLines > 0 ? data.totalLines : 1,
      lineText: typeof data.lineText === 'string' ? data.lineText : '',
      prevLine: typeof data.prevLine === 'string' ? data.prevLine : '',
      nextLine: typeof data.nextLine === 'string' ? data.nextLine : '',
      timestamp: data.timestamp,
    };
  } catch {
    safeUnlink(handoffFile);
    return undefined;
  }
}

function safeUnlink(filePath: string): void {
  try {
    fs.unlinkSync(filePath);
  } catch {
    // ignore
  }
}

/**
 * 通用 Notebook Cell 精准定位算法（不限 .ipynb，适用于所有 Notebook 类型）：
 * 综合当前行文本、前后文行匹配与全局相对位置进行打分消歧。
 */
export function matchNotebookCellLine(
  cellLinesList: ReadonlyArray<ReadonlyArray<string>>,
  handoff: JumpHandoffPayload
): CellMatchResult | undefined {
  if (cellLinesList.length === 0) {
    return undefined;
  }

  const totalCellLines = Math.max(
    1,
    cellLinesList.reduce((sum, lines) => sum + Math.max(1, lines.length), 0)
  );
  const targetRatio = Math.min(1, Math.max(0, handoff.line / Math.max(1, handoff.totalLines)));

  const targetExact = handoff.lineText;
  const targetTrim = handoff.lineText.trim();
  const prevTrim = handoff.prevLine.trim();
  const nextTrim = handoff.nextLine.trim();

  let bestScore = -1;
  let bestResult: CellMatchResult | undefined;

  let globalLine = 0;
  for (let cellIdx = 0; cellIdx < cellLinesList.length; cellIdx++) {
    const lines = cellLinesList[cellIdx];
    for (let lineIdx = 0; lineIdx < lines.length; lineIdx++) {
      const current = lines[lineIdx];
      const currentTrim = current.trim();
      const prevLine = lineIdx > 0 ? lines[lineIdx - 1].trim() : '';
      const nextLine = lineIdx + 1 < lines.length ? lines[lineIdx + 1].trim() : '';

      let score = 0;
      if (targetTrim.length > 0) {
        if (current === targetExact) {
          score += 200;
        } else if (currentTrim === targetTrim) {
          score += 160;
        } else {
          globalLine++;
          continue;
        }
      } else {
        // 光标落在空行时，要求当前行也是空行，再靠上下文匹配
        if (currentTrim.length > 0) {
          globalLine++;
          continue;
        }
        if (prevTrim.length === 0 && nextTrim.length === 0) {
          globalLine++;
          continue;
        }
        score += 40;
      }

      if (prevTrim.length > 0 && prevLine === prevTrim) {
        score += 100;
      }
      if (nextTrim.length > 0 && nextLine === nextTrim) {
        score += 100;
      }

      // 相对位置消歧（多个相同代码块时优先选位置最接近的一个，权重 0..30）
      const candidateRatio = globalLine / totalCellLines;
      const ratioBonus = Math.max(0, 30 - Math.abs(candidateRatio - targetRatio) * 30);
      score += ratioBonus;

      if (score > bestScore) {
        bestScore = score;
        bestResult = {
          cellIndex: cellIdx,
          lineInCell: lineIdx,
          column: Math.max(0, Math.min(handoff.column, current.length)),
        };
      }

      globalLine++;
    }
    if (lines.length === 0) {
      globalLine++;
    }
  }

  // 若完全无文本命中（例如内容未同步），退化为按相对位置映射到对应 Cell
  if (!bestResult) {
    const fallbackCell = Math.min(
      cellLinesList.length - 1,
      Math.max(0, Math.floor(targetRatio * cellLinesList.length))
    );
    return {
      cellIndex: fallbackCell,
      lineInCell: 0,
      column: 0,
    };
  }

  return bestResult;
}
