import fs from 'node:fs/promises';
import path from 'node:path';
import os from 'node:os';

/**
 * Manages conversation lifecycle for monitoring:
 * - RUNNING: actively executing (no top-right dot)
 * - NEEDS_INPUT: waiting for user answer / approval (blue top-right dot)
 * - COMPLETED_UNREAD: completed and awaiting user acknowledgment (green top-right dot)
 * - VIEWED: acknowledged by user -> logo disappears until a new run/version arrives
 */
export class MonitorStateManager {
  constructor(options = {}) {
    this.stateFile = options.stateFile ?? null;
    this.recentWindowMs = options.recentWindowMs ?? 30 * 60 * 1000;
    this.hostName = options.hostName ?? os.hostname();
    this.hostAddress = options.hostAddress ?? '';
    this.viewedTokens = new Map();
    this.seenRunningAt = new Map();
    this.demoItems = new Map();
    this.demoTimers = new Set();
    this.initialized = false;
    this.lastSnapshot = {
      generatedAtMs: Date.now(),
      hostName: this.hostName,
      hostAddress: this.hostAddress,
      summary: { runningCount: 0, needsInputCount: 0, unreadCompletedCount: 0, totalMonitored: 0 },
      items: [],
    };
  }

  setHostInfo(hostName, hostAddress) {
    this.hostName = hostName || this.hostName;
    this.hostAddress = hostAddress || this.hostAddress;
  }

  async load() {
    if (!this.stateFile) return;
    try {
      const raw = await fs.readFile(this.stateFile, 'utf8');
      const parsed = JSON.parse(raw);
      if (parsed && typeof parsed.viewedTokens === 'object') {
        for (const [key, token] of Object.entries(parsed.viewedTokens)) {
          this.viewedTokens.set(key, String(token));
        }
      }
    } catch (err) {
      if (err.code !== 'ENOENT') {
        console.warn('[state] Failed to load viewed-state.json:', err.message);
      }
    }
  }

  async save() {
    if (!this.stateFile) return;
    await fs.mkdir(path.dirname(this.stateFile), { recursive: true });
    const data = {
      updatedAt: new Date().toISOString(),
      viewedTokens: Object.fromEntries(this.viewedTokens.entries()),
    };
    await fs.writeFile(this.stateFile, JSON.stringify(data, null, 2), 'utf8');
  }

  /**
   * Reconciles raw polled conversations into monitored snapshot.
   */
  async ingest(rawItems, now = Date.now()) {
    const merged = [...rawItems, ...this.demoItems.values()];
    const monitored = [];
    let stateChanged = false;

    for (const raw of merged) {
      const key = `${raw.agent}:${raw.conversationId}`;
      const completionToken = `${raw.status}:${raw.turnCount ?? 0}:${raw.updatedAtMs ?? 0}`;

      if (raw.status === 'RUNNING') {
        if (!this.seenRunningAt.has(key)) {
          this.seenRunningAt.set(key, now);
        }
        monitored.push({
          key,
          agent: raw.agent,
          conversationId: raw.conversationId,
          title: raw.title,
          summary: raw.summary ?? '',
          lastUserPrompt: raw.lastUserPrompt || raw.summary || raw.title,
          hostName: raw.hostName || this.hostName,
          hostAddress: raw.hostAddress || this.hostAddress,
          workspace: raw.workspace ?? '',
          model: raw.model ?? '',
          turnCount: raw.turnCount ?? 0,
          status: 'RUNNING',
          completionToken,
          updatedAtMs: raw.updatedAtMs ?? now,
          startedAtMs: this.seenRunningAt.get(key),
          source: raw.source ?? 'adapter',
        });
        continue;
      }

      // On first boot, auto-baseline historical non-running conversations older than recentWindowMs
      if (!this.initialized && !this.viewedTokens.has(key)) {
        const ageMs = now - (raw.updatedAtMs ?? 0);
        if (ageMs > this.recentWindowMs) {
          this.viewedTokens.set(key, completionToken);
          stateChanged = true;
          continue;
        }
      }

      const viewedToken = this.viewedTokens.get(key);
      if (viewedToken === completionToken) {
        // Viewed conversations disappear and are no longer monitored
        this.seenRunningAt.delete(key);
        continue;
      }

      const startedAtMs = this.seenRunningAt.get(key) ?? null;
      this.seenRunningAt.delete(key);

      const mappedStatus = raw.status === 'NEEDS_INPUT' ? 'NEEDS_INPUT' : 'COMPLETED_UNREAD';

      monitored.push({
        key,
        agent: raw.agent,
        conversationId: raw.conversationId,
        title: raw.title,
        summary: raw.summary ?? '',
        lastUserPrompt: raw.lastUserPrompt || raw.summary || raw.title,
        hostName: raw.hostName || this.hostName,
        hostAddress: raw.hostAddress || this.hostAddress,
        workspace: raw.workspace ?? '',
        model: raw.model ?? '',
        turnCount: raw.turnCount ?? 0,
        status: mappedStatus,
        completionToken,
        updatedAtMs: raw.updatedAtMs ?? now,
        startedAtMs,
        source: raw.source ?? 'adapter',
      });
    }

    if (!this.initialized) {
      this.initialized = true;
    }

    if (stateChanged) {
      await this.save();
    }

    // Priority order: NEEDS_INPUT (blue dot) -> COMPLETED_UNREAD (green dot) -> RUNNING
    const rank = { NEEDS_INPUT: 0, COMPLETED_UNREAD: 1, RUNNING: 2 };
    monitored.sort((a, b) => {
      if (rank[a.status] !== rank[b.status]) {
        return rank[a.status] - rank[b.status];
      }
      return (b.updatedAtMs ?? 0) - (a.updatedAtMs ?? 0);
    });

    const runningCount = monitored.filter((i) => i.status === 'RUNNING').length;
    const needsInputCount = monitored.filter((i) => i.status === 'NEEDS_INPUT').length;
    const unreadCompletedCount = monitored.filter((i) => i.status === 'COMPLETED_UNREAD').length;

    const snapshot = {
      generatedAtMs: now,
      hostName: this.hostName,
      hostAddress: this.hostAddress,
      summary: {
        runningCount,
        needsInputCount,
        unreadCompletedCount,
        totalMonitored: monitored.length,
      },
      items: monitored,
    };

    const changed = snapshotFingerprint(this.lastSnapshot) !== snapshotFingerprint(snapshot);
    this.lastSnapshot = snapshot;
    return { snapshot, changed };
  }

  async acknowledge(key) {
    const target = this.lastSnapshot.items.find((item) => item.key === key);
    if (!target) {
      return { acknowledged: false, key };
    }
    this.viewedTokens.set(key, target.completionToken);
    if (this.demoItems.has(key)) {
      this.demoItems.delete(key);
    }
    await this.save();
    return { acknowledged: true, key };
  }

  async acknowledgeAllCompleted() {
    let count = 0;
    for (const item of this.lastSnapshot.items) {
      if (item.status === 'COMPLETED_UNREAD' || item.status === 'NEEDS_INPUT') {
        this.viewedTokens.set(item.key, item.completionToken);
        if (this.demoItems.has(item.key)) {
          this.demoItems.delete(item.key);
        }
        count += 1;
      }
    }
    if (count > 0) {
      await this.save();
    }
    return { acknowledgedCount: count };
  }

  triggerDemo({
    agent = 'antigravity',
    title,
    lastUserPrompt,
    targetState = 'COMPLETED',
    completeAfterMs = 3500,
    onUpdate,
  } = {}) {
    const normalizedAgent = agent === 'dsh' ? 'dsh' : 'antigravity';
    const finalStatus = targetState === 'NEEDS_INPUT' ? 'NEEDS_INPUT' : 'COMPLETED';
    const conversationId = `demo-${Date.now().toString(36)}`;
    const key = `${normalizedAgent}:${conversationId}`;
    const now = Date.now();

    const defaultTitle =
      finalStatus === 'NEEDS_INPUT'
        ? normalizedAgent === 'dsh'
          ? 'dsh：部署前环境参数确认'
          : 'Antigravity：SpatialUI 主题方案确认'
        : normalizedAgent === 'dsh'
          ? 'dsh：重构网络层单元测试'
          : 'Antigravity：构建空间悬浮监测条';

    const defaultPrompt =
      finalStatus === 'NEEDS_INPUT'
        ? '请帮我配置生产环境参数，有不确定的地方先问我'
        : '帮我编译并验证最新的 PICO Spatial Debug APK';

    const item = {
      agent: normalizedAgent,
      conversationId,
      title: title || defaultTitle,
      summary: '正在执行中，数秒后切换状态…',
      lastUserPrompt: lastUserPrompt || defaultPrompt,
      hostName: this.hostName,
      hostAddress: this.hostAddress,
      workspace: 'pico space pro',
      model: normalizedAgent === 'dsh' ? 'deepseek-v4.1-flash' : 'Antigravity',
      turnCount: 1,
      status: 'RUNNING',
      updatedAtMs: now,
      source: 'demo',
    };

    this.demoItems.set(key, item);
    if (typeof onUpdate === 'function') onUpdate();

    if (completeAfterMs > 0) {
      const timer = setTimeout(() => {
        this.demoTimers.delete(timer);
        const existing = this.demoItems.get(key);
        if (!existing) return;
        this.demoItems.set(key, {
          ...existing,
          status: finalStatus,
          turnCount: 2,
          updatedAtMs: Date.now(),
          summary:
            finalStatus === 'NEEDS_INPUT'
              ? 'Agent 正在等待你回答问题或确认操作'
              : '任务已执行完成，等待你查看',
        });
        if (typeof onUpdate === 'function') onUpdate();
      }, completeAfterMs);
      timer.unref?.();
      this.demoTimers.add(timer);
    }

    return { key, conversationId, agent: normalizedAgent, targetState: finalStatus, completeAfterMs };
  }

  dispose() {
    for (const timer of this.demoTimers) {
      clearTimeout(timer);
    }
    this.demoTimers.clear();
  }
}

function snapshotFingerprint(snapshot) {
  return JSON.stringify(
    snapshot.items.map((i) => ({
      key: i.key,
      status: i.status,
      title: i.title,
      lastUserPrompt: i.lastUserPrompt,
      completionToken: i.completionToken,
    }))
  );
}
