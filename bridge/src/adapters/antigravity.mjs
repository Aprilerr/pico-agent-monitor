import fs from 'node:fs/promises';
import path from 'node:path';
import os from 'node:os';

const DEFAULT_RUNNING_WINDOW_MS = 10_000;

/**
 * Antigravity adapter:
 * 1) Primary: Connect HTTP+JSON ConversationService/ListConversations
 *    enriched with lastUserPrompt & NEEDS_INPUT signal from local transcript.
 * 2) Fallback: Scans ~/.gemini/antigravity/brain/<conversationId>.
 */
export class AntigravityAdapter {
  constructor(options = {}) {
    this.lsAddress = options.lsAddress ?? process.env.ANTIGRAVITY_LS_ADDRESS ?? '';
    this.csrfToken = options.csrfToken ?? process.env.ANTIGRAVITY_CSRF_TOKEN ?? '';
    this.brainDir =
      options.brainDir ??
      process.env.ANTIGRAVITY_BRAIN_DIR ??
      path.join(os.homedir(), '.gemini', 'antigravity', 'brain');
    this.runningWindowMs = options.runningWindowMs ?? DEFAULT_RUNNING_WINDOW_MS;
    this.lastMode = 'uninitialized';
    this.lastError = null;
  }

  getStatus() {
    return {
      agent: 'antigravity',
      mode: this.lastMode,
      healthy: this.lastError === null,
      error: this.lastError,
    };
  }

  async poll() {
    if (this.lsAddress && this.csrfToken) {
      try {
        const items = await this.#pollConnectApi();
        this.lastMode = 'connect-api';
        this.lastError = null;
        return items;
      } catch (err) {
        this.lastError = `Connect API fallback: ${err.message}`;
      }
    }

    try {
      const items = await this.#pollBrainDir();
      this.lastMode = 'brain-dir';
      this.lastError = null;
      return items;
    } catch (err) {
      this.lastMode = 'unavailable';
      this.lastError = err.message;
      return [];
    }
  }

  async #pollConnectApi() {
    const url = `http://${this.lsAddress}/product.v1.ConversationService/ListConversations`;
    const response = await fetch(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'Connect-Protocol-Version': '1',
        'x-antigravity-csrf-token': this.csrfToken,
      },
      body: JSON.stringify({ pageSize: 50, includeArchived: false }),
      signal: AbortSignal.timeout(3000),
    });

    if (!response.ok) {
      throw new Error(`HTTP ${response.status}`);
    }

    const payload = await response.json();
    const conversations = Array.isArray(payload.conversations) ? payload.conversations : [];

    const results = [];
    for (const conv of conversations) {
      const id = String(conv.id ?? '');
      const title =
        conv.annotations?.title?.trim() ||
        conv.state?.summary?.trim() ||
        `Antigravity ${id.slice(0, 8)}`;
      const runState = conv.state?.runState ?? 'RUN_STATE_IDLE';
      const isRunning = runState === 'RUN_STATE_RUNNING' || runState === 'RUN_STATE_CANCELLING';
      const updatedAtMs = conv.state?.updateTime
        ? Date.parse(conv.state.updateTime)
        : Date.now();

      const transcriptMeta = await this.#extractBrainMeta(path.join(this.brainDir, id), id);
      const status = isRunning
        ? 'RUNNING'
        : transcriptMeta.needsInput
          ? 'NEEDS_INPUT'
          : 'COMPLETED';

      results.push({
        agent: 'antigravity',
        conversationId: id,
        title: truncate(title, 64),
        summary: truncate(conv.state?.summary?.trim() || transcriptMeta.lastUserPrompt || '', 120),
        lastUserPrompt: transcriptMeta.lastUserPrompt || truncate(title, 80),
        workspace: conv.metadata?.projectId || 'Antigravity',
        model: 'Antigravity',
        turnCount: transcriptMeta.lineCount,
        status,
        updatedAtMs: Number.isFinite(updatedAtMs) ? updatedAtMs : Date.now(),
        source: 'connect-api',
      });
    }

    return results;
  }

  async #pollBrainDir() {
    let entries;
    try {
      entries = await fs.readdir(this.brainDir, { withFileTypes: true });
    } catch (err) {
      if (err.code === 'ENOENT') return [];
      throw err;
    }

    const now = Date.now();
    const results = [];

    for (const entry of entries) {
      if (!entry.isDirectory()) continue;
      if (entry.name.startsWith('.') || entry.name === 'tempmediaStorage') continue;

      const convDir = path.join(this.brainDir, entry.name);
      const transcriptPath = path.join(convDir, '.system_generated', 'logs', 'transcript.jsonl');

      let stat;
      try {
        stat = await fs.stat(transcriptPath);
      } catch {
        try {
          stat = await fs.stat(convDir);
        } catch {
          continue;
        }
      }

      const updatedAtMs = Math.round(stat.mtimeMs);
      const isRunning = now - updatedAtMs <= this.runningWindowMs;
      const meta = await this.#extractBrainMeta(convDir, entry.name);
      const status = isRunning
        ? 'RUNNING'
        : meta.needsInput
          ? 'NEEDS_INPUT'
          : 'COMPLETED';

      results.push({
        agent: 'antigravity',
        conversationId: entry.name,
        title: meta.title,
        summary: meta.lastUserPrompt,
        lastUserPrompt: meta.lastUserPrompt,
        workspace: 'Antigravity',
        model: 'Antigravity',
        turnCount: meta.lineCount,
        status,
        updatedAtMs,
        source: 'brain-dir',
      });
    }

    return results;
  }

  async #extractBrainMeta(convDir, convId) {
    const transcriptPath = path.join(convDir, '.system_generated', 'logs', 'transcript.jsonl');
    let title = `Antigravity ${convId.slice(0, 8)}`;
    let lastUserPrompt = '';
    let lastAssistantText = '';
    let needsInput = false;
    let lineCount = 0;

    try {
      const content = await fs.readFile(transcriptPath, 'utf8');
      const lines = content.split('\n').filter((line) => line.trim().length > 0);
      lineCount = lines.length;

      // Read tail window for fast parsing
      const windowLines = lines.slice(-30);
      for (const line of windowLines) {
        try {
          const obj = JSON.parse(line);
          const role = String(obj.role ?? obj.type ?? '').toLowerCase();
          const text = extractTextFromRecord(obj);
          if (role.includes('user') && text) {
            lastUserPrompt = truncate(text, 100);
            if (title.startsWith('Antigravity ')) {
              title = truncate(text, 48);
            }
          } else if (role.includes('assistant') || role.includes('model')) {
            if (text) lastAssistantText = text;
            const rawLine = line.toLowerCase();
            if (rawLine.includes('ask_question') || rawLine.includes('"requestfeedback":true')) {
              needsInput = true;
            } else if (text) {
              needsInput = looksLikeQuestionForUser(text);
            }
          }
        } catch {
          // ignore malformed jsonl line
        }
      }
    } catch {
      // transcript absent
    }

    return {
      title,
      lastUserPrompt,
      lastAssistantText: truncate(lastAssistantText, 120),
      needsInput,
      lineCount,
    };
  }
}

export function looksLikeQuestionForUser(text) {
  if (!text) return false;
  const tail = text.trim().slice(-160);
  if (/[？?]\s*$/.test(tail)) return true;
  return /(请确认|是否批准|请回复|请选择|你希望|请问|confirm|please choose|would you like)/i.test(tail);
}

function extractTextFromRecord(obj) {
  const candidates = [
    obj.user_request,
    obj.text,
    obj.content,
    obj.message,
    typeof obj.prompt === 'string' ? obj.prompt : '',
  ];
  for (const c of candidates) {
    if (typeof c === 'string' && c.trim().length > 0) {
      return c.trim().replace(/\s+/g, ' ');
    }
  }
  return '';
}

function truncate(text, maxLen) {
  if (!text) return '';
  return text.length > maxLen ? `${text.slice(0, maxLen - 1)}…` : text;
}
