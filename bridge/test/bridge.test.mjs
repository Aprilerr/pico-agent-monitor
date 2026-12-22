import test from 'node:test';
import assert from 'node:assert/strict';
import os from 'node:os';
import path from 'node:path';
import fs from 'node:fs/promises';
import { MonitorStateManager } from '../src/state-manager.mjs';
import { parseDshSession } from '../src/adapters/dsh.mjs';
import { createBridgeServer } from '../src/server.mjs';

test('parseDshSession accurately detects RUNNING and COMPLETED states', () => {
  const runningJson = {
    version: 7,
    record: {
      identity: { cwd: 'workspace/demo-project' },
      rows: {
        title: { val: '重构网关服务' },
        turnBoundary: { val: { openTurnStartSeq: 42, lastTurn: 3 } },
        approvalState: { val: { turnOpen: true } },
        sessionStats: { val: { turns: 3, openStep: 44, pendingCalls: {} } },
        modelSelection: { val: { lastUsed: { model: 'deepseek-v4.1-flash' } } },
        timeContext: { val: { lastMessageTime: 1795000000000 } },
        turnOutline: { val: { turns: [{ turn: 1, prompt: '帮我重构网关' }] } },
        sessionListMetadata: { val: { blank: false } },
      },
    },
  };

  const running = parseDshSession('session-run-1', runningJson, 1795000000000);
  assert.equal(running.status, 'RUNNING');
  assert.equal(running.agent, 'dsh');
  assert.equal(running.title, '重构网关服务');
  assert.equal(running.turnCount, 3);

  const completedJson = structuredClone(runningJson);
  completedJson.record.rows.turnBoundary.val.openTurnStartSeq = null;
  completedJson.record.rows.approvalState.val.turnOpen = false;
  completedJson.record.rows.sessionStats.val.openStep = null;

  const completed = parseDshSession('session-run-1', completedJson, 1795000005000);
  assert.equal(completed.status, 'COMPLETED');
  assert.equal(completed.lastUserPrompt, '帮我重构网关');

  const questionJson = structuredClone(completedJson);
  questionJson.record.rows.turnOutline.val.turns[0].response = '请问你希望保留旧的路由配置吗？';
  const needsInput = parseDshSession('session-q-1', questionJson, 1795000008000);
  assert.equal(needsInput.status, 'NEEDS_INPUT');
});

test('MonitorStateManager removes viewed conversations and re-monitors on new turn', async () => {
  const tmpDir = await fs.mkdtemp(path.join(os.tmpdir(), 'agent-monitor-test-'));
  const stateFile = path.join(tmpDir, 'viewed-state.json');
  const manager = new MonitorStateManager({ stateFile, recentWindowMs: 30 * 60 * 1000 });
  await manager.load();

  const now = 1_800_000_000_000;

  // 1. First poll: 1 running, 1 recent completed, 1 very old completed (auto-baselined)
  let res = await manager.ingest(
    [
      {
        agent: 'antigravity',
        conversationId: 'conv-1',
        title: '正在构建 APK',
        status: 'RUNNING',
        turnCount: 1,
        updatedAtMs: now - 5_000,
      },
      {
        agent: 'dsh',
        conversationId: 'conv-2',
        title: '刚完成的调研',
        status: 'COMPLETED',
        turnCount: 4,
        updatedAtMs: now - 60_000,
      },
      {
        agent: 'dsh',
        conversationId: 'conv-old',
        title: '上个月的旧对话',
        status: 'COMPLETED',
        turnCount: 2,
        updatedAtMs: now - 5 * 24 * 60 * 60 * 1000,
      },
    ],
    now
  );

  assert.equal(res.snapshot.summary.runningCount, 1);
  assert.equal(res.snapshot.summary.unreadCompletedCount, 1);
  assert.equal(res.snapshot.items.length, 2);
  assert.equal(res.snapshot.items[0].key, 'dsh:conv-2');
  assert.equal(res.snapshot.items[0].status, 'COMPLETED_UNREAD');

  // 2. Acknowledge conv-2 -> disappears from monitored list
  const ack = await manager.acknowledge('dsh:conv-2');
  assert.equal(ack.acknowledged, true);

  res = await manager.ingest(
    [
      {
        agent: 'antigravity',
        conversationId: 'conv-1',
        title: '正在构建 APK',
        status: 'COMPLETED',
        turnCount: 2,
        updatedAtMs: now + 5_000,
      },
      {
        agent: 'dsh',
        conversationId: 'conv-2',
        title: '刚完成的调研',
        status: 'COMPLETED',
        turnCount: 4,
        updatedAtMs: now - 60_000,
      },
    ],
    now + 5_000
  );

  assert.equal(res.snapshot.items.length, 1);
  assert.equal(res.snapshot.items[0].key, 'antigravity:conv-1');
  assert.equal(res.snapshot.items[0].status, 'COMPLETED_UNREAD');

  // 3. conv-2 starts a brand new turn -> automatically re-enters monitoring
  res = await manager.ingest(
    [
      {
        agent: 'dsh',
        conversationId: 'conv-2',
        title: '刚完成的调研',
        status: 'RUNNING',
        turnCount: 5,
        updatedAtMs: now + 10_000,
      },
    ],
    now + 10_000
  );

  assert.equal(res.snapshot.items.length, 1);
  assert.equal(res.snapshot.items[0].key, 'dsh:conv-2');
  assert.equal(res.snapshot.items[0].status, 'RUNNING');

  await fs.rm(tmpDir, { recursive: true, force: true });
});

test('Bridge HTTP API end-to-end: health, demo trigger, conversations, and ack', async () => {
  const fakeAgy = {
    getStatus: () => ({ agent: 'antigravity', mode: 'mock', healthy: true, error: null }),
    poll: async () => [],
  };
  const fakeDsh = {
    getStatus: () => ({ agent: 'dsh', mode: 'mock', healthy: true, error: null }),
    poll: async () => [],
  };

  const bridge = await createBridgeServer({
    port: 0,
    enableDiscovery: false,
    pollIntervalMs: 60_000,
    stateFile: null,
    antigravityAdapter: fakeAgy,
    dshAdapter: fakeDsh,
  });

  try {
    const base = `http://127.0.0.1:${bridge.port}`;

    const health = await fetch(`${base}/api/health`).then((r) => r.json());
    assert.equal(health.ok, true);
    assert.equal(health.adapters.length, 2);

    const triggered = await fetch(`${base}/api/demo/trigger`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ agent: 'dsh', title: '测试完成提示', completeAfterMs: 120 }),
    }).then((r) => r.json());

    assert.equal(triggered.snapshot.summary.runningCount, 1);

    await new Promise((r) => setTimeout(r, 220));
    const afterComplete = await fetch(`${base}/api/conversations`).then((r) => r.json());
    assert.equal(afterComplete.summary.unreadCompletedCount, 1);
    assert.equal(afterComplete.items[0].status, 'COMPLETED_UNREAD');

    const acked = await fetch(
      `${base}/api/conversations/${encodeURIComponent(triggered.key)}/ack`,
      { method: 'POST' }
    ).then((r) => r.json());

    assert.equal(acked.acknowledged, true);
    assert.equal(acked.snapshot.summary.totalMonitored, 0);

    const needsInputDemo = await fetch(`${base}/api/demo/trigger`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        agent: 'antigravity',
        title: '等待用户回答',
        lastUserPrompt: '请帮我设计缩小版 UI',
        targetState: 'NEEDS_INPUT',
        completeAfterMs: 100,
      }),
    }).then((r) => r.json());

    await new Promise((r) => setTimeout(r, 200));
    const qSnap = await fetch(`${base}/api/conversations`).then((r) => r.json());
    assert.equal(qSnap.summary.needsInputCount, 1);
    assert.equal(qSnap.items[0].status, 'NEEDS_INPUT');
    assert.equal(qSnap.items[0].lastUserPrompt, '请帮我设计缩小版 UI');
    assert.ok(qSnap.items[0].hostName.length > 0);
    assert.equal(needsInputDemo.targetState, 'NEEDS_INPUT');
  } finally {
    await bridge.close();
  }
});
