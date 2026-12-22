# Agent Monitor — PICO Space Pro 局域网 Agent 状态监测空间组件

面向 **PICO Space Pro（PICO OS 6 / Spatial SDK 6.3.4）** 的空间效率组件，实时监测局域网内开发机上运行的 **Antigravity** 与 **dsh（DeepSeek Harness）** 对话状态：

- **正在执行（`RUNNING`）**：实时展示活跃中的对话、工作区、模型与回合信息
- **已完成 · 待查看（`COMPLETED_UNREAD`）**：对话执行完毕后置顶高亮提醒并累加未读角标
- **查看后不再监控（`VIEWED`）**：点击“已查看”或“全部已查看”后立即移出监控列表并持久化；仅当该对话发起新一轮任务时才会重新进入监控

## 目录结构

```text
agent-monitor/
├── docs/
│   └── ARCHITECTURE.md          # 完整系统架构、状态机与协议设计文档
├── bridge/                      # 局域网开发机采集与推送服务（Node.js 20+，零外部依赖）
│   ├── src/
│   │   ├── adapters/
│   │   │   ├── antigravity.mjs  # Antigravity Connect HTTP API + ~/.gemini/antigravity/brain 兜底
│   │   │   └── dsh.mjs          # dsh (~/.dsh/storages/session_projcache/sessions/*.json) 实时解析
│   │   ├── state-manager.mjs    # RUNNING -> COMPLETED_UNREAD -> VIEWED 状态机与持久化
│   │   └── server.mjs           # HTTP REST + SSE (:7890) + UDP 自动发现广播 (:7891)
│   └── test/bridge.test.mjs     # 单元与端到端 HTTP 测试
└── app/                         # PICO Spatial SDK 6.3.4 Android/Kotlin 空间组件工程（100% SpatialUI）
    └── src/main/java/com/pico/agentmonitor/
        ├── Main.kt              # DefaultWindowContainer + PicoTheme + windowConstraints
        ├── content/HomePage.kt  # SpatialUI 空间状态监测面板
        └── data/                # LanMonitorClient (HTTP+SSE)、LanDiscoveryListener (UDP)、MonitorController
```

## 快速上手

### 1. 在局域网开发机启动 Bridge 服务

```powershell
cd bridge
npm start
```

启动后终端会打印本机局域网地址（例如 `http://192.168.1.100:7890`），并自动通过 UDP `:7891` 广播发现信标。

### 2. 编译与安装 PICO Spatial 应用

使用便携版 JDK 21 构建 Debug APK：

```powershell
.\gradlew.bat assembleDebug
```

产物位于：`app/build/outputs/apk/debug/app-debug.apk`。

连接 PICO Space Pro（或 PICO 模拟器）后可通过 ADB 安装：

```powershell
adb install -r "app\build\outputs\apk\debug\app-debug.apk"
```

### 3. 在 PICO Space Pro 中连接与联调

1. 确保 PICO Space Pro 与运行 `bridge` 的开发机处于**同一局域网 Wi-Fi**。
2. 打开 **Agent Monitor** 空间面板：
   - 若局域网允许 UDP 广播，顶部“局域网设置”会自动出现你的开发机，一键点击即可连接；
   - 也可手动填入 `http://<宿主机IP>:7890`（及可选 `BRIDGE_TOKEN`）点击 **连接**。
3. 在“局域网设置”中可直接点击 **模拟 Antigravity 完成** 或 **模拟 dsh 完成**，4 秒后体验从“执行中”自动变为“已完成 · 待查看”以及点击“已查看”移出监控的完整闭环。
