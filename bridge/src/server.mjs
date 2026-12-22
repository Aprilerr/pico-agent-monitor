import http from 'node:http';
import dgram from 'node:dgram';
import os from 'node:os';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { AntigravityAdapter } from './adapters/antigravity.mjs';
import { DshAdapter } from './adapters/dsh.mjs';
import { MonitorStateManager } from './state-manager.mjs';

const __dirname = path.dirname(fileURLToPath(import.meta.url));

let cachedLanAddresses = [];

export function getLanAddresses() {
  try {
    const interfaces = os.networkInterfaces();
    const addresses = [];
    for (const list of Object.values(interfaces)) {
      for (const iface of list ?? []) {
        if (iface.family === 'IPv4' && !iface.internal) {
          addresses.push(iface.address);
        }
      }
    }
    if (addresses.length > 0) {
      cachedLanAddresses = addresses;
    }
    return addresses;
  } catch {
    // Windows sleep/wake or VPN/Wi-Fi adapter switch can transiently throw uv_interface_addresses
    return cachedLanAddresses;
  }
}

export async function createBridgeServer(options = {}) {
  const port = Number(options.port ?? process.env.PORT ?? 7890);
  const host = options.host ?? process.env.HOST ?? '0.0.0.0';
  const discoveryPort = Number(options.discoveryPort ?? process.env.DISCOVERY_PORT ?? 7891);
  const enableDiscovery = options.enableDiscovery ?? process.env.DISABLE_DISCOVERY !== '1';
  const pollIntervalMs = Number(options.pollIntervalMs ?? process.env.POLL_INTERVAL_MS ?? 2000);
  const token = options.token ?? process.env.BRIDGE_TOKEN ?? '';

  const antigravity = options.antigravityAdapter ?? new AntigravityAdapter();
  const dsh = options.dshAdapter ?? new DshAdapter();
  const stateFile =
    options.stateFile !== undefined
      ? options.stateFile
      : path.resolve(__dirname, '..', 'data', 'viewed-state.json');

  const lanAddresses = getLanAddresses();
  const primaryLanIp = lanAddresses.find((ip) => ip.startsWith('192.168.') || ip.startsWith('10.')) ?? lanAddresses[0] ?? '127.0.0.1';

  const manager =
    options.stateManager ??
    new MonitorStateManager({
      stateFile,
      hostName: os.hostname(),
      hostAddress: primaryLanIp,
      recentWindowMs: Number(process.env.RECENT_WINDOW_MINUTES ?? 30) * 60 * 1000,
    });
  manager.setHostInfo(os.hostname(), primaryLanIp);

  await manager.load();

  const sseClients = new Set();

  async function refreshAndBroadcast(forceBroadcast = false) {
    const [agyItems, dshItems] = await Promise.all([antigravity.poll(), dsh.poll()]);
    const { snapshot, changed } = await manager.ingest([...agyItems, ...dshItems]);
    if (changed || forceBroadcast) {
      const payload = `event: snapshot\ndata: ${JSON.stringify(snapshot)}\n\n`;
      for (const res of sseClients) {
        res.write(payload);
      }
    }
    return snapshot;
  }

  await refreshAndBroadcast(false);

  const server = http.createServer(async (req, res) => {
    setCorsHeaders(res);

    if (req.method === 'OPTIONS') {
      res.writeHead(204);
      res.end();
      return;
    }

    const reqUrl = new URL(req.url ?? '/', `http://${req.headers.host ?? 'localhost'}`);

    if (token && reqUrl.pathname !== '/api/health') {
      const provided =
        req.headers['x-bridge-token'] || reqUrl.searchParams.get('token') || '';
      if (provided !== token) {
        sendJson(res, 401, { error: 'Unauthorized: invalid bridge token' });
        return;
      }
    }

    try {
      if (req.method === 'GET' && reqUrl.pathname === '/api/health') {
        sendJson(res, 200, {
          ok: true,
          service: 'pico-agent-monitor-bridge',
          hostname: os.hostname(),
          port,
          lanAddresses: getLanAddresses(),
          tokenRequired: Boolean(token),
          adapters: [antigravity.getStatus(), dsh.getStatus()],
          summary: manager.lastSnapshot.summary,
        });
        return;
      }

      if (req.method === 'GET' && reqUrl.pathname === '/api/conversations') {
        const snapshot = await refreshAndBroadcast(false);
        sendJson(res, 200, snapshot);
        return;
      }

      if (req.method === 'GET' && reqUrl.pathname === '/api/events') {
        res.writeHead(200, {
          'Content-Type': 'text/event-stream; charset=utf-8',
          'Cache-Control': 'no-cache, no-transform',
          Connection: 'keep-alive',
        });
        res.write(`event: snapshot\ndata: ${JSON.stringify(manager.lastSnapshot)}\n\n`);
        sseClients.add(res);
        req.on('close', () => {
          sseClients.delete(res);
        });
        return;
      }

      if (req.method === 'POST' && reqUrl.pathname === '/api/conversations/ack-all') {
        const result = await manager.acknowledgeAllCompleted();
        const snapshot = await refreshAndBroadcast(true);
        sendJson(res, 200, { ...result, snapshot });
        return;
      }

      const ackMatch = reqUrl.pathname.match(/^\/api\/conversations\/(.+)\/ack$/);
      if (req.method === 'POST' && ackMatch) {
        const key = decodeURIComponent(ackMatch[1]);
        const result = await manager.acknowledge(key);
        const snapshot = await refreshAndBroadcast(true);
        sendJson(res, 200, { ...result, snapshot });
        return;
      }

      if (req.method === 'POST' && reqUrl.pathname === '/api/demo/trigger') {
        const body = await readJsonBody(req);
        const demo = manager.triggerDemo({
          agent: body.agent,
          title: body.title,
          lastUserPrompt: body.lastUserPrompt,
          targetState: body.targetState,
          completeAfterMs: body.completeAfterMs ?? 3500,
          onUpdate: () => {
            refreshAndBroadcast(true).catch(() => {});
          },
        });
        const snapshot = await refreshAndBroadcast(true);
        sendJson(res, 200, { ...demo, snapshot });
        return;
      }

      sendJson(res, 404, { error: 'Not found' });
    } catch (err) {
      sendJson(res, 500, { error: err.message });
    }
  });

  const pollTimer = setInterval(() => {
    refreshAndBroadcast(false).catch((err) => {
      console.error('[bridge] poll error:', err.message);
    });
  }, pollIntervalMs);
  pollTimer.unref?.();

  let udpSocket = null;
  let udpTimer = null;

  await new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(port, host, resolve);
  });

  const actualPort = server.address().port;

  if (enableDiscovery) {
    try {
      udpSocket = dgram.createSocket({ type: 'udp4', reuseAddr: true });
      udpSocket.bind(() => {
        try {
          udpSocket.setBroadcast(true);
        } catch {
          // ignore if broadcast is restricted
        }
      });

      const sendBeacon = () => {
        try {
          const lanAddresses = getLanAddresses();
          const beacon = Buffer.from(
            JSON.stringify({
              service: 'pico-agent-monitor',
              hostname: os.hostname(),
              port: actualPort,
              addresses: lanAddresses,
              tokenRequired: Boolean(token),
              runningCount: manager.lastSnapshot.summary.runningCount,
              unreadCompletedCount: manager.lastSnapshot.summary.unreadCompletedCount,
            })
          );
          udpSocket.send(beacon, 0, beacon.length, discoveryPort, '255.255.255.255', () => {});
        } catch {
          // Ignore transient network interface errors during sleep/wake or adapter switches
        }
      };

      udpTimer = setInterval(sendBeacon, 3000);
      udpTimer.unref?.();
      sendBeacon();
    } catch {
      // UDP discovery is optional
    }
  }

  return {
    server,
    port: actualPort,
    manager,
    refreshAndBroadcast,
    async close() {
      clearInterval(pollTimer);
      if (udpTimer) clearInterval(udpTimer);
      if (udpSocket) {
        try {
          udpSocket.close();
        } catch {
          // ignore
        }
      }
      manager.dispose();
      for (const client of sseClients) {
        client.end();
      }
      sseClients.clear();
      await new Promise((resolve) => server.close(resolve));
    },
  };
}

function setCorsHeaders(res) {
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type, X-Bridge-Token');
}

function sendJson(res, statusCode, payload) {
  res.writeHead(statusCode, { 'Content-Type': 'application/json; charset=utf-8' });
  res.end(JSON.stringify(payload));
}

async function readJsonBody(req) {
  const chunks = [];
  for await (const chunk of req) {
    chunks.push(chunk);
  }
  if (chunks.length === 0) return {};
  try {
    return JSON.parse(Buffer.concat(chunks).toString('utf8'));
  } catch {
    return {};
  }
}

const isMain = process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (isMain) {
  createBridgeServer()
    .then(({ port }) => {
      const ips = getLanAddresses();
      console.log(`[pico-agent-monitor-bridge] Running on port ${port}`);
      console.log(`  Local:   http://127.0.0.1:${port}/api/health`);
      for (const ip of ips) {
        console.log(`  LAN:     http://${ip}:${port}`);
      }
      console.log(`  UDP Beacon: 255.255.255.255:${process.env.DISCOVERY_PORT ?? 7891}`);
    })
    .catch((err) => {
      console.error('[pico-agent-monitor-bridge] Failed to start:', err);
      process.exit(1);
    });
}
