# PICO Agent Monitor Bridge（局域网宿主机服务）

在运行 **Antigravity** 和 **dsh（DeepSeek Harness）** 的局域网开发机上启动本服务，PICO Space Pro 中的空间组件即可通过局域网实时监控各对话的执行与完成状态。

## 快速启动

要求：Node.js 20+（零外部依赖，无需 `npm install`）。

```powershell
cd bridge
npm start
```

启动后会输出本机局域网 IP，例如：
- `http://192.168.1.100:7890`
- 同时每 3 秒在 UDP `7891` 广播发现信标，PICO 端可自动发现或手动填入上述地址。

## 可选环境变量

| 变量 | 默认值 | 说明 |
| :--- | :--- | :--- |
| `PORT` | `7890` | HTTP / SSE 服务端口 |
| `DISCOVERY_PORT` | `7891` | UDP 局域网自动发现广播端口 |
| `BRIDGE_TOKEN` | 空（不鉴权） | 设置后 PICO 端需在连接设置中填入相同 Token |
| `RECENT_WINDOW_MINUTES` | `30` | 启动时自动纳入未读监控的近期已完成窗口（分钟） |
| `ANTIGRAVITY_LS_ADDRESS` / `ANTIGRAVITY_CSRF_TOKEN` | 自动降级 | 提供时优先走 Antigravity Connect HTTP API，未提供时自动回退扫描 `~/.gemini/antigravity/brain` |

## Windows 局域网防火墙放行

若 PICO Space Pro 与本机在同一 Wi-Fi 下无法访问 `7890`，请在管理员 PowerShell 中放行入站端口：

```powershell
New-NetFirewallRule -DisplayName "PICO Agent Monitor Bridge" -Direction Inbound -Protocol TCP -LocalPort 7890 -Action Allow
```

## 运行测试

```powershell
npm test
```
