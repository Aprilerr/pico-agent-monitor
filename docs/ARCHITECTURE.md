# PICO Space Pro 局域网 Agent 状态监测空间组件 — 系统方案设计

## 1. 目标与核心场景

在开发机（PC / Mac）上并行运行多个 AI Coding Agent（**Antigravity** 与 **dsh / DeepSeek Harness**）时，用户佩戴 PICO Space Pro 处理其他任务，希望在空间视野侧边常驻一个轻量级空间组件，实时掌握局域网内开发机上各 Agent 对话的状态：

1. **正在执行（`RUNNING`）**：实时展示哪些对话正在跑任务。
2. **已完成 · 未查看（`COMPLETED_UNREAD`）**：对话执行完毕后立即置顶高亮提示并累加未读角标。
3. **查看后不再监控（`VIEWED`）**：用户在空间组件中点击“已查看”或“全部已读”后，该对话立即移出监控列表不再打扰；只有当该对话后续开启新一轮执行产生新完成版本时，才会重新进入监控。

---

## 2. 总体架构（局域网双端分离）

```mermaid
flowchart LR
    subgraph PC["局域网开发机 (Windows / macOS / Linux)"]
        AGY["Antigravity\n(Connect HTTP API / brain 目录)"]
        DSH["dsh (DeepSeek Harness)\n(~/.dsh/storages/session_projcache)"]
        BRIDGE["Agent Monitor Bridge\n(Node.js :7890 HTTP/SSE + :7891 UDP 广播)"]
        STORE["viewed-state.json\n(已读版本持久化)"]
        AGY --> BRIDGE
        DSH --> BRIDGE
        BRIDGE <--> STORE
    end

    subgraph PICO["PICO Space Pro (PICO OS 6 / Spatial SDK 6.3)"]
        DISCOVERY["UDP 局域网自动发现\n(:7891) / 手动 IP 配置"]
        CLIENT["LanMonitorClient\n(HTTP REST + SSE 实时流 + 轮询兜底)"]
        UI["SpatialUI 空间监测组件\n(Planar DefaultWindowContainer + PicoTheme)"]
        DISCOVERY --> CLIENT
        CLIENT --> UI
    end

    BRIDGE -- "LAN HTTP / SSE (:7890)" --> CLIENT
    BRIDGE -. "LAN UDP Broadcast (:7891)" .-> DISCOVERY
    UI -- "POST /ack 标记已查看" --> BRIDGE
```

---

## 3. 多 Agent 采集适配器设计

### 3.1 Antigravity 适配器（`bridge/src/adapters/antigravity.mjs`）

采用“官方本地 API 优先 + 本地文件兜底”双通道：

| 通道 | 数据源 | 状态判定 | 适用场景 |
| :--- | :--- | :--- | :--- |
| **主通道（权威）** | `POST http://$ANTIGRAVITY_LS_ADDRESS/product.v1.ConversationService/ListConversations`（携带 `Connect-Protocol-Version: 1` 与 `x-antigravity-csrf-token`） | `state.runState === "RUN_STATE_RUNNING"` → `RUNNING`；`RUN_STATE_IDLE` → `COMPLETED` | Bridge 由 Antigravity 环境启动或配置了 LS 地址与 CSRF Token |
| **兜底通道（零配置）** | 扫描 `~/.gemini/antigravity/brain/<conversationId>` 下的目录修改时间与 `.system_generated/logs/transcript.jsonl` | 8 秒内持续写入 → `RUNNING`；停止写入且存在完整日志 → `COMPLETED` | Bridge 在独立终端直接启动、未注入环境变量时自动降级可用 |

### 3.2 dsh（DeepSeek Harness）适配器（`bridge/src/adapters/dsh.mjs`）

直接读取 dsh 实时维护的会话投影缓存 `~/.dsh/storages/session_projcache/sessions/*.json`（纯 UTF-8 JSON，无需解压 `.zstd`）：

- **唯一标识**：文件名去掉 `.json`（如 `session-670ca1bd-...`）
- **标题**：`record.rows.title.val`，若为空则回退至首条 `turnOutline.val.turns[0].prompt` 截断
- **工作区**：`record.identity.cwd`
- **模型**：`record.rows.modelSelection.val.lastUsed.model`
- **回合数**：`record.rows.turnBoundary.val.lastTurn`
- **精确运行态判定**：
  - 满足以下任一条件即为 **`RUNNING`**：
    - `record.rows.turnBoundary.val.openTurnStartSeq !== null`
    - `record.rows.approvalState.val.turnOpen === true`
    - `record.rows.sessionStats.val.openStep !== null`
    - `Object.keys(record.rows.sessionStats.val.pendingCalls || {}).length > 0`
  - 否则且 `lastStepBoundary.kind === "end"` → **`COMPLETED`**
- **更新时间**：`record.rows.timeContext.val.lastMessageTime` 与文件 `mtimeMs` 取最大值

---

## 4. 状态机与“查看后不再监控”机制

每个对话以 `key = "${agent}:${conversationId}"` 作为全局唯一键，并生成完成版本指纹：

```text
completionToken = "${turnCount}:${updatedAtMs}"
```

### 状态流转

```mermaid
stateDiagram-v2
    [*] --> Baseline: Bridge 启动，超过基线窗口的旧已完成对话记入已读
    [*] --> RUNNING: 检测到执行中
    Baseline --> RUNNING: 旧对话发起新一轮执行
    RUNNING --> COMPLETED_UNREAD: 执行结束，产生新 completionToken
    COMPLETED_UNREAD --> VIEWED: 用户在 PICO 点击“已查看” / “全部已读”
    VIEWED --> [*]: 从监控列表移除，不再展示
    VIEWED --> RUNNING: 该对话再次发起新任务（自动重新监控）
```

- **持久化**：已查看记录保存在 `bridge/data/viewed-state.json`，重启 Bridge 不丢失已读状态。
- **首次启动防刷屏**：超过 `RECENT_WINDOW_MINUTES`（默认 30 分钟）的历史已完成对话在首次扫描时自动归入基线，不触发误报；正在执行的对话无论存在多久都会立刻监控。

---

## 5. 局域网通信协议（Bridge ↔ PICO Spatial）

| 端点 | 方法 | 用途 |
| :--- | :--- | :--- |
| `/api/health` | `GET` | 返回宿主机名、局域网 IPv4 列表、端口、Antigravity 与 dsh 适配器状态 |
| `/api/conversations` | `GET` | 返回当前监控中的快照：`summary`（`runningCount`、`unreadCompletedCount`）与 `items[]` |
| `/api/conversations/:key/ack` | `POST` | 标记单条对话为“已查看”，立即从监控列表移除并广播新快照 |
| `/api/conversations/ack-all` | `POST` | 一键标记全部“已完成 · 未查看”对话为已查看 |
| `/api/events` | `GET` | SSE 实时事件流（`event: snapshot`），状态变化实时推送 |
| `/api/demo/trigger` | `POST` | 联调测试接口：可模拟一条 Antigravity 或 dsh 对话执行并在数秒后完成 |
| UDP `:7891` | Broadcast | 每 3 秒发送 JSON 信标，供 PICO 端局域网自动发现宿主机 |

> **安全边界**：可选环境变量 `BRIDGE_TOKEN`，配置后 PICO 端在请求头携带 `X-Bridge-Token` 即可鉴权，防止同局域网未授权访问。

---

## 6. PICO Spatial 空间组件设计（透明背景缩小版 Logo 悬浮条）

遵循 PICO 官方认证 Skill `pico-spatial-app-designer` 与 `spatial-design-to-app`（`planar.md`、`hover.md`、`material.md`、`text-and-colors.md`）：

- **透明悬浮窗口**：`DefaultWindowContainer` 默认尺寸 `560×300 dp`（`minWidth=340dp, minHeight=200dp`），设置 `materialbackground = 0`（全透明窗口背景）与 `captionbar = 1`（3 秒无操作自动隐藏窗口栏），开启 `WorldScale.Dynamic` 与 `wideColorGamut`。
- **一 Session 一 Logo 横向排列**：
  - 每个监控中的 session 渲染为一个 `60×60 dp` 的局部玻璃质感 Logo 徽章（原生 `backgroundMaterial(enable = true, style = Material.Regular)` + `spatialHoverEffect(style = SpatialHoverStyle.Highlight)`），内置高精度矢量图标 `ic_agent_antigravity.xml` 与 `ic_agent_dsh.xml`。
  - **三态右上角角标**：
    - `RUNNING`（执行中）：无右上角点，底部柔和运行指示条。
    - `COMPLETED_UNREAD`（已完成 · 未查看）：右上角弹出**绿色小点**（`PicoTheme.colorScheme.passable`）。
    - `NEEDS_INPUT`（等待回答 / 审批）：右上角弹出**蓝色小点**（`AppColors.needsInputBlue` `#3B82F6`，Display-P3）。
- **凝视（Hover）与选中下方悬浮信息卡**：
  - 看向或点击任意 Logo 时，在其正下方弹出局部原生玻璃信息卡，展示：**Session 当前命名**、**运行机器（主机名 + 局域网 IP）**与**上一次用户提问（`lastUserPrompt`）**。
  - 点击卡片中的“已查看 · 隐藏图标”（或二次点击已完成/待回答 Logo）即调用 `/ack`，该 Logo 立刻从悬浮条中消失不再监控。
