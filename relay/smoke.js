'use strict';

/**
 * Self-contained smoke test for the CrimsonDesk relay.
 *
 * Spawns relay/server.js on a random port, connects a fake phone over the
 * tunnel, answers `req` frames with canned responses, and asserts the public
 * surface behaves per docs/RELAY_ARCHITECTURE.md.
 *
 * No external services, no network access. Exits non-zero on any failure.
 */

const { spawn } = require('node:child_process');
const { once } = require('node:events');
const net = require('node:net');
const path = require('node:path');
const assert = require('node:assert/strict');
const WebSocket = require('ws');

const SERVER = path.join(__dirname, 'server.js');

const RELAY_TOKEN = 'smoke-relay-token-6c1f0f8a';
const BRIDGE_TOKEN = 'smoke-bridge-token-2b9d47e3';
const AGENT_TOKEN = 'agent-bearer-9f3a51';

const children = new Set();
const results = [];

// --------------------------------------------------------------- test runner

async function check(name, fn) {
  try {
    await fn();
    results.push({ name, ok: true });
    console.log(`  ok   ${name}`);
  } catch (err) {
    results.push({ name, ok: false, err });
    console.log(`  FAIL ${name}`);
    console.log(`       ${err && err.message ? err.message : err}`);
  }
}

function log(msg) {
  console.log(msg);
}

// ------------------------------------------------------------------- helpers

function freePort() {
  return new Promise((resolve, reject) => {
    const srv = net.createServer();
    srv.unref();
    srv.on('error', reject);
    srv.listen(0, '127.0.0.1', () => {
      const { port } = srv.address();
      srv.close(() => resolve(port));
    });
  });
}

function startRelay(port, extraEnv = {}) {
  const child = spawn(process.execPath, [SERVER], {
    cwd: __dirname,
    env: {
      ...process.env,
      PORT: String(port),
      RELAY_TOKEN,
      BRIDGE_TOKEN,
      PUBLIC_URL: `http://127.0.0.1:${port}`,
      AGENT_TARGET_PORT: '18766',
      BRIDGE_TARGET_PORT: '18765',
      ...extraEnv,
    },
    stdio: ['ignore', 'pipe', 'pipe'],
  });

  const output = [];
  child.stdout.on('data', (b) => output.push(String(b)));
  child.stderr.on('data', (b) => output.push(String(b)));
  child.output = output;
  child.port = port;
  child.base = `http://127.0.0.1:${port}`;
  child.wsBase = `ws://127.0.0.1:${port}`;

  children.add(child);
  child.on('exit', () => children.delete(child));
  return child;
}

function stopChild(child) {
  return new Promise((resolve) => {
    if (!child || child.exitCode !== null || child.signalCode !== null) {
      resolve();
      return;
    }
    const done = once(child, 'exit');
    child.kill('SIGTERM');
    const kill = setTimeout(() => child.kill('SIGKILL'), 4000);
    done.then(() => {
      clearTimeout(kill);
      resolve();
    });
  });
}

async function waitFor(fn, { timeoutMs = 8000, intervalMs = 50 } = {}) {
  const deadline = Date.now() + timeoutMs;
  let lastErr;
  while (Date.now() < deadline) {
    try {
      const value = await fn();
      if (value) return value;
    } catch (err) {
      lastErr = err;
    }
    await new Promise((r) => setTimeout(r, intervalMs));
  }
  throw new Error(`timed out after ${timeoutMs}ms${lastErr ? `: ${lastErr.message}` : ''}`);
}

async function httpJson(url, options = {}) {
  const res = await fetch(url, options);
  const text = await res.text();
  let body;
  try {
    body = text ? JSON.parse(text) : null;
  } catch {
    body = text;
  }
  return { status: res.status, headers: res.headers, body, text };
}

function openTunnel(wsBase, token = RELAY_TOKEN) {
  return new Promise((resolve, reject) => {
    const ws = new WebSocket(`${wsBase}/tunnel`, {
      headers: { authorization: `Bearer ${token}` },
    });
    ws.once('open', () => {
      ws.removeListener('error', onError);
      resolve(ws);
    });
    const onError = (err) => {
      ws.removeListener('open', onOpen);
      reject(err);
    };
    const onOpen = () => ws.removeListener('error', onError);
    ws.once('error', onError);
  });
}

function expectUpgradeRejected(wsBase, token) {
  return new Promise((resolve, reject) => {
    const ws = new WebSocket(`${wsBase}/tunnel?token=${encodeURIComponent(token)}`);
    const settle = (value) => {
      try {
        ws.terminate();
      } catch {
        /* ignore */
      }
      resolve(value);
    };
    ws.once('unexpected-response', (_req, res) => settle(`status ${res.statusCode}`));
    ws.once('open', () => {
      try {
        ws.terminate();
      } catch {
        /* ignore */
      }
      reject(new Error('tunnel opened with a bad token'));
    });
    ws.once('error', (err) => settle(err.message));
  });
}

/** Act as the phone: answer req frames with a canned response. */
function playPhone(ws, { answer = true } = {}) {
  const seen = [];
  ws.on('message', (data) => {
    let msg;
    try {
      msg = JSON.parse(String(data));
    } catch {
      return;
    }
    if (!msg || typeof msg !== 'object') return;

    if (msg.type === 'ping') {
      ws.send(JSON.stringify({ type: 'pong' }));
      return;
    }
    if (msg.type !== 'req') return;

    seen.push(msg);
    if (!answer) return;

    const payload = {
      ok: true,
      source: 'canned-phone',
      method: msg.method,
      path: msg.path,
      echoBody: msg.body,
      sawApiKey: Boolean(msg.headers && Object.prototype.hasOwnProperty.call(msg.headers, 'x-api-key')),
      authorization: (msg.headers && msg.headers.authorization) || null,
    };

    ws.send(JSON.stringify({
      type: 'res',
      id: msg.id,
      status: 200,
      headers: { 'content-type': 'application/json', 'x-phone': 'canned' },
      body: JSON.stringify(payload),
    }));
  });
  return seen;
}

// ---------------------------------------------------------------------- main

async function main() {
  const port = await freePort();
  const relay = startRelay(port);
  const base = relay.base;
  const wsBase = relay.wsBase;

  log('CrimsonDesk relay smoke test');
  log(`  relay pid ${relay.pid} on ${base}`);
  log('');

  let phone = null;
  let timeoutRelay = null;

  try {
    await waitFor(async () => {
      const r = await httpJson(`${base}/health`);
      return r.status === 200;
    });
    log('  relay is up');
    log('');

    // ---------------------------------------------------------- no phone yet

    await check('GET /health is offline before any tunnel', async () => {
      const r = await httpJson(`${base}/health`);
      assert.equal(r.status, 200);
      assert.equal(r.body.ok, true);
      assert.equal(r.body.service, 'crimsondesk-relay');
      assert.equal(r.body.version, '1.0.0');
      assert.equal(r.body.phoneConnected, false);
      assert.equal(r.body.phoneVersion, null);
      assert.equal(typeof r.body.uptimeSeconds, 'number');
    });

    await check('GET / is a JSON index of public bases', async () => {
      const r = await httpJson(`${base}/`);
      assert.equal(r.status, 200);
      assert.equal(r.body.ok, true);
      assert.equal(r.body.endpoints.agentApi, `${base}/v1`);
      assert.equal(r.body.endpoints.mt5Bridge, `${base}/mt5`);
      assert.equal(r.body.endpoints.tunnel, `ws://127.0.0.1:${port}/tunnel`);
      assert.equal(r.body.phone.connected, false);
    });

    await check('GET / returns landing HTML when Accept includes text/html', async () => {
      const res = await fetch(`${base}/`, {
        headers: { accept: 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8' },
      });
      const text = await res.text();
      assert.equal(res.status, 200);
      assert.match(res.headers.get('content-type') || '', /^text\/html;\s*charset=utf-8/i);
      assert.match(text, /Kurenai/);
      assert.match(text, /紅/);
      assert.match(text, /id="agent"/);
      assert.doesNotMatch(text, /CrimsonDesk/);
      assert.ok(!text.includes(RELAY_TOKEN), 'landing HTML must not contain the relay token');
      assert.ok(!text.includes(BRIDGE_TOKEN), 'landing HTML must not contain the bridge token');
      assert.ok(!text.includes(AGENT_TOKEN), 'landing HTML must not contain an agent token');
    });

    await check('GET /home always returns the landing HTML', async () => {
      const res = await fetch(`${base}/home`, { headers: { accept: 'application/json' } });
      const text = await res.text();
      assert.equal(res.status, 200);
      assert.match(res.headers.get('content-type') || '', /^text\/html;\s*charset=utf-8/i);
      assert.match(text, /Kurenai/);
      assert.match(text, /id="features"/);
    });

    await check('GET / with Accept: application/json keeps the JSON index', async () => {
      const r = await httpJson(`${base}/`, { headers: { accept: 'application/json' } });
      assert.equal(r.status, 200);
      assert.equal(r.body.ok, true);
      assert.equal(typeof r.body.endpoints, 'object');
    });

    await check('GET /v1/* is 503 while the phone is offline', async () => {
      const r = await httpJson(`${base}/v1/health`);
      assert.equal(r.status, 503);
      assert.deepEqual(r.body, { ok: false, error: 'phone_offline' });
    });

    await check('GET /mt5/* is 401 without the bridge key', async () => {
      const r = await httpJson(`${base}/mt5/api/health`);
      assert.equal(r.status, 401);
      assert.deepEqual(r.body, { ok: false, error: 'unauthorized' });
    });

    await check('tunnel upgrade rejects a wrong token', async () => {
      const outcome = await expectUpgradeRejected(wsBase, 'not-the-token');
      assert.match(String(outcome), /401/);
    });

    // ------------------------------------------------------------- with phone

    phone = await openTunnel(wsBase);
    const seen = playPhone(phone);
    phone.send(JSON.stringify({ type: 'hello', device: 'crimsondesk', version: '11.3.17' }));

    await check('GET /health reports the connected phone and its version', async () => {
      const r = await waitFor(async () => {
        const res = await httpJson(`${base}/health`);
        return res.body && res.body.phoneConnected && res.body.phoneVersion === '11.3.17' ? res : null;
      });
      assert.equal(r.body.phoneConnected, true);
      assert.equal(r.body.phoneVersion, '11.3.17');
    });

    await check('GET /v1/health proxies the phone response', async () => {
      const r = await httpJson(`${base}/v1/health`, {
        headers: { authorization: `Bearer ${AGENT_TOKEN}` },
      });
      assert.equal(r.status, 200);
      assert.equal(r.headers.get('x-phone'), 'canned');
      assert.equal(r.body.source, 'canned-phone');
      assert.equal(r.body.path, '/v1/health');
    });

    await check('GET /v1/* forwards Authorization and the query string untouched', async () => {
      const r = await httpJson(`${base}/v1/state?full=1`, {
        headers: { authorization: `Bearer ${AGENT_TOKEN}` },
      });
      assert.equal(r.status, 200);
      assert.equal(r.body.path, '/v1/state?full=1');
      assert.equal(r.body.authorization, `Bearer ${AGENT_TOKEN}`);
      assert.equal(r.body.sawApiKey, false);
    });

    await check('POST /v1/* forwards the request body', async () => {
      const payload = JSON.stringify({ symbol: 'EURUSD', lots: 0.1 });
      const r = await httpJson(`${base}/v1/bots`, {
        method: 'POST',
        headers: { 'content-type': 'application/json', authorization: `Bearer ${AGENT_TOKEN}` },
        body: payload,
      });
      assert.equal(r.status, 200);
      assert.equal(r.body.method, 'POST');
      assert.equal(r.body.echoBody, payload);
    });

    await check('GET /mt5/* is 401 with a wrong bridge key', async () => {
      const r = await httpJson(`${base}/mt5/api/health`, { headers: { 'x-api-key': 'wrong' } });
      assert.equal(r.status, 401);
      assert.deepEqual(r.body, { ok: false, error: 'unauthorized' });
    });

    await check('GET /mt5/api/health works with the key, strips the prefix and the key', async () => {
      const r = await httpJson(`${base}/mt5/api/health?probe=1`, {
        headers: { 'x-api-key': BRIDGE_TOKEN },
      });
      assert.equal(r.status, 200);
      assert.equal(r.body.source, 'canned-phone');
      assert.equal(r.body.path, '/api/health?probe=1');
      assert.equal(r.body.sawApiKey, false);
    });

    await check('an unknown route is 404 JSON', async () => {
      const r = await httpJson(`${base}/nope`);
      assert.equal(r.status, 404);
      assert.equal(r.body.error, 'not_found');
    });

    await check('a body over 1 MiB is 413', async () => {
      const r = await httpJson(`${base}/v1/bots`, {
        method: 'POST',
        headers: { 'content-type': 'application/octet-stream' },
        body: 'x'.repeat(1024 * 1024 + 16),
      });
      assert.equal(r.status, 413);
      assert.equal(r.body.ok, false);
    });

    await check('a newer tunnel replaces the old one with close code 4000', async () => {
      const first = await openTunnel(wsBase);
      const closed = once(first, 'close');
      const second = await openTunnel(wsBase);
      playPhone(second);
      const [code] = await closed;
      assert.equal(code, 4000);
      second.close();
      await once(second, 'close');
      // The main phone socket was replaced too; reconnect it for later checks.
      phone = await openTunnel(wsBase);
      playPhone(phone);
      phone.send(JSON.stringify({ type: 'hello', device: 'crimsondesk', version: '11.3.17' }));
      await waitFor(async () => (await httpJson(`${base}/health`)).body.phoneConnected === true);
    });

    // ------------------------------------------------- 15 s timeout (504 path)

    const timeoutPort = await freePort();
    timeoutRelay = startRelay(timeoutPort, { REQUEST_TIMEOUT_MS: '400' });
    await waitFor(async () => (await httpJson(`${timeoutRelay.base}/health`)).status === 200);
    const silentPhone = await openTunnel(timeoutRelay.wsBase);
    playPhone(silentPhone, { answer: false });
    await waitFor(async () => (await httpJson(`${timeoutRelay.base}/health`)).body.phoneConnected === true);

    await check('an unanswered request returns 504 phone_timeout', async () => {
      const r = await httpJson(`${timeoutRelay.base}/v1/health`);
      assert.equal(r.status, 504);
      assert.deepEqual(r.body, { ok: false, error: 'phone_timeout' });
    });

    silentPhone.close();
    await once(silentPhone, 'close');
    await stopChild(timeoutRelay);
    timeoutRelay = null;

    // ------------------------------------------------------ phone goes away

    await check('closing the tunnel makes /v1/* return 503 phone_offline', async () => {
      phone.close();
      await once(phone, 'close');
      phone = null;

      await waitFor(async () => (await httpJson(`${base}/health`)).body.phoneConnected === false);

      const r = await httpJson(`${base}/v1/health`);
      assert.equal(r.status, 503);
      assert.deepEqual(r.body, { ok: false, error: 'phone_offline' });
    });

    await check('the relay logs no bodies, tokens or headers', async () => {
      const text = relay.output.join('');
      const lines = text.split('\n').filter((line) => line.startsWith('[relay] ') && line.includes('ms'));
      assert.ok(lines.length > 0, 'expected request log lines');
      for (const line of lines) {
        assert.doesNotMatch(line, /Bearer/i);
        assert.doesNotMatch(line, new RegExp(RELAY_TOKEN));
        assert.doesNotMatch(line, new RegExp(BRIDGE_TOKEN));
        assert.doesNotMatch(line, new RegExp(AGENT_TOKEN));
        assert.doesNotMatch(line, /canned-phone/);
        assert.doesNotMatch(line, /symbol|lots/);
        assert.doesNotMatch(line, /\?/);
      }
      assert.ok(seen.length > 0, 'fake phone should have received frames');
    });
  } finally {
    if (phone) {
      try {
        phone.close();
      } catch {
        /* ignore */
      }
    }
    if (timeoutRelay) await stopChild(timeoutRelay);
    await stopChild(relay);
  }

  const failures = results.filter((r) => !r.ok);

  log('');
  if (failures.length > 0) {
    log(`FAILED ${failures.length}/${results.length} checks`);
    log('');
    log('relay output:');
    log(relay.output.join('').replace(/^/gm, '  | '));
    process.exitCode = 1;
    return;
  }

  log(`PASSED ${results.length}/${results.length} checks`);
}

main().catch((err) => {
  console.error('');
  console.error(`smoke test crashed: ${err && err.stack ? err.stack : err}`);
  process.exitCode = 1;
}).finally(async () => {
  await Promise.all([...children].map((child) => stopChild(child)));
});
