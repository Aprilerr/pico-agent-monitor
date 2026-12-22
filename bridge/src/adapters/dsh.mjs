import fs from 'node:fs/promises';
import path from 'node:path';
import os from 'node:os';
import { looksLikeQuestionForUser } from './antigravity.mjs';

/**
 * dsh (DeepSeek Harness) adapter:
 * Reads ~/.dsh/storages/session_projcache/sessions/*.json
 */
export class DshAdapter {
  constructor(options = {}) {
    this.sessionsDir =
      options.sessionsDir ??
      process.env.DSH_SESSIONS_DIR ??
      path.join(os.homedir(), '.dsh', 'storages', 'session_projcache', 'sessions');
    this.lastError = null;
    this.sessionCount = 0;
  }

  getStatus() {
    return {
      agent: 'dsh',
      mode: 'session-projcache',
      healthy: this.lastError === null,
      sessionCount: this.sessionCount,
      error: this.lastError,
    };
  }

  async poll() {
    let entries;
    try {
      entries = await fs.readdir(this.sessionsDir, { withFileTypes: true });
    } catch (err) {
      if (err.code === 'ENOENT') {
        this.lastError = null;
        this.sessionCount = 0;
        return [];
      }
      this.lastError = err.message;
      return [];
    }

    const items = [];
    for (const entry of entries) {
      if (!entry.isFile() || !entry.name.endsWith('.json')) continue;
      const fullPath = path.join(this.sessionsDir, entry.name);
      try {
        const [raw, stat] = await Promise.all([
          fs.readFile(fullPath, 'utf8'),
          fs.stat(fullPath),
        ]);
        const parsed = JSON.parse(raw);
        const item = parseDshSession(entry.name.replace(/\.json$/i, ''), parsed, stat.mtimeMs);
        if (item) items.push(item);
      } catch {
        // Skip partially written or unreadable cache files during live updates
      }
    }

    this.lastError = null;
    this.sessionCount = items.length;
    return items;
  }
}

export function parseDshSession(fileSessionId, json, fileMtimeMs = Date.now()) {
  const record = json?.record;
  const rows = record?.rows;
  if (!record || !rows) return null;

  const isBlank = rows.sessionListMetadata?.val?.blank === true;
  const turns = rows.turnOutline?.val?.turns ?? [];
  if (isBlank && turns.length === 0) return null;

  const turnBoundary = rows.turnBoundary?.val ?? {};
  const approvalState = rows.approvalState?.val ?? {};
  const sessionStats = rows.sessionStats?.val ?? {};
  const planState = rows.plan?.val ?? {};
  const pendingCalls = sessionStats.pendingCalls ?? {};
  const pendingCount = Object.keys(pendingCalls).length;

  const isTurnOpen =
    (turnBoundary.openTurnStartSeq !== null && turnBoundary.openTurnStartSeq !== undefined) ||
    approvalState.turnOpen === true ||
    (sessionStats.openStep !== null && sessionStats.openStep !== undefined);

  const lastTurnObj = Array.isArray(turns) && turns.length > 0 ? turns[turns.length - 1] : null;
  const lastResponse = typeof lastTurnObj?.response === 'string' ? lastTurnObj.response.trim() : '';

  // Detect NEEDS_INPUT: awaiting approval, pending plan confirmation, or ended turn asking a question
  const awaitingApproval =
    Boolean(approvalState.pending) ||
    (pendingCount > 0 && approvalState.policy === 'ask' && !sessionStats.openStep);
  const awaitingPlanConfirmation = Boolean(planState.wanted && !planState.running);
  const endedWithQuestion = !isTurnOpen && looksLikeQuestionForUser(lastResponse);

  let status = 'COMPLETED';
  if (awaitingApproval || awaitingPlanConfirmation) {
    status = 'NEEDS_INPUT';
  } else if (isTurnOpen || pendingCount > 0) {
    status = 'RUNNING';
  } else if (endedWithQuestion) {
    status = 'NEEDS_INPUT';
  }

  const rawTitle =
    rows.title?.val?.trim() ||
    rows.titleInput?.val?.first?.text?.trim() ||
    lastTurnObj?.prompt?.trim() ||
    `dsh ${fileSessionId.slice(0, 8)}`;

  const lastUserPrompt =
    lastTurnObj?.prompt?.trim() ||
    rows.titleInput?.val?.first?.text?.trim() ||
    '';

  const workspace = rows.workingDirectory?.val || record.identity?.cwd || 'dsh';
  const model = rows.modelSelection?.val?.lastUsed?.model || 'deepseek';
  const turnCount = Number(turnBoundary.lastTurn ?? sessionStats.turns ?? turns.length ?? 0);

  const timeCtx = Number(rows.timeContext?.val?.lastMessageTime ?? 0);
  const lastPromptAt = Number(rows.sessionListMetadata?.val?.lastPromptAt ?? 0);
  const updatedAtMs = Math.max(
    Number.isFinite(timeCtx) ? timeCtx : 0,
    Number.isFinite(lastPromptAt) ? lastPromptAt : 0,
    Math.round(fileMtimeMs)
  );

  return {
    agent: 'dsh',
    conversationId: fileSessionId,
    title: truncate(rawTitle.replace(/\s+/g, ' '), 64),
    summary: truncate(lastUserPrompt.replace(/\s+/g, ' '), 120),
    lastUserPrompt: truncate(lastUserPrompt.replace(/\s+/g, ' '), 120),
    workspace: path.basename(workspace) || workspace,
    model,
    turnCount,
    status,
    updatedAtMs,
    source: 'session-projcache',
  };
}

function truncate(text, maxLen) {
  if (!text) return '';
  return text.length > maxLen ? `${text.slice(0, maxLen - 1)}…` : text;
}
