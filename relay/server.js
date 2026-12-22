'use strict';

/**
 * CrimsonDesk relay.
 *
 * Holds exactly one outbound WebSocket per phone and turns public HTTP requests
 * into frames on that socket. The phone executes every request locally and
 * returns the response over the same socket. This process never dials the phone
 * itself: 127.0.0.1:8765 / 8766 are reachable only from the phone.
 *
 * See docs/RELAY_ARCHITECTURE.md for the binding contract.
 */

const http = require('node:http');
const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const { WebSocketServer, WebSocket } = require('ws');

const SERVICE = 'crimsondesk-relay';
const VERSION = '1.0.0';

const MAX_BODY_BYTES = 1024 * 1024; // 1 MiB
// Contract value is 15 s; the env override exists so the smoke test can prove
// the 504 path without waiting 15 seconds.
const REQUEST_TIMEOUT_MS = Number(process.env.REQUEST_TIMEOUT_MS) > 0
  ? Number(process.env.REQUEST_TIMEOUT_MS)
  : 15_000;
const PING_INTERVAL_MS = 20_000;
const MAX_MISSED_PONGS = 2;

const TUNNEL_PATH = '/tunnel';
const CLOSE_REPLACED = 4000;
const LANDING_FILE = path.join(__dirname, 'landing.html');
let landingCache = null;

const PORT = Number(process.env.PORT) || 8080;
const RELAY_TOKEN = process.env.RELAY_TOKEN || '';
const BRIDGE_TOKEN = process.env.BRIDGE_TOKEN || '';
const PUBLIC_URL = (process.env.PUBLIC_URL || 'https://crimsondesk-relay.onrender.com').replace(/\/+$/, '');

// Informational only: these ports live on the phone. The relay forwards frames
// over the tunnel and never opens a connection to them.
const AGENT_TARGET_PORT = Number(process.env.AGENT_TARGET_PORT) || 8766;
const BRIDGE_TARGET_PORT = Number(process.env.BRIDGE_TARGET_PORT) || 8765;

const HOP_BY_HOP = new Set([
  'connection',
  'keep-alive',
  'proxy-authenticate',
  'proxy-authorization',
  'te',
  'trailer',
  'transfer-encoding',
  'upgrade',
]);

// Never forwarded to the phone: framing, hop-by-hop, and request-length headers
// the phone re-computes from the body it receives.
const REQUEST_STRIP = new Set([
  ...HOP_BY_HOP,
  'host',
  'content-length',
  'content-encoding',
  'expect',
]);

const startedAt = Date.now();

/** @type {{ ws: WebSocket|null, version: string|null, connectedAt: number|null }} */
const phone = { ws: null, version: null, connectedAt: null };

/**
 * id -> { resolve, reject, timer, ws }
 * @type {Map<string, {resolve: Function, reject: Function, timer: NodeJS.Timeout, ws: WebSocket}>}
 */
const pending = new Map();

// ---------------------------------------------------------------- utilities

function relayError(code, message) {
  const err = new Error(message || code);
  err.code = code;
  return err;
}

/** Length-independent constant-time string compare. */
function safeEqual(a, b) {
  if (typeof a !== 'string' || typeof b !== 'string' || a.length === 0 || b.length === 0) return false;
  const ab = Buffer.from(a, 'utf8');
  const bb = Buffer.from(b, 'utf8');
  if (ab.length !== bb.length) return false;
  return crypto.timingSafeEqual(ab, bb);
}

function uptimeSeconds() {
  return Math.floor((Date.now() - startedAt) / 1000);
}

function isPhoneConnected() {
  return Boolean(phone.ws && phone.ws.readyState === WebSocket.OPEN);
}

function bearerFrom(headerValue) {
  if (typeof headerValue !== 'string') return '';
  const m = /^Bearer\s+(.+)$/i.exec(headerValue.trim());
  return m ? m[1].trim() : '';
}

function sendJson(res, status, payload) {
  if (res.headersSent) {
    res.end();
    return;
  }
  const body = JSON.stringify(payload);
  res.writeHead(status, {
    'content-type': 'application/json; charset=utf-8',
    'content-length': Buffer.byteLength(body),
    'cache-control': 'no-store',
  });
  res.end(body);
}

function sendHtml(req, res) {
  if (res.headersSent) {
    res.end();
    return;
  }
  let body;
  try {
    if (landingCache === null) landingCache = fs.readFileSync(LANDING_FILE, 'utf8');
    body = landingCache;
  } catch {
    sendJson(res, 500, { ok: false, error: 'landing_unavailable' });
    return;
  }
  res.writeHead(200, {
    'content-type': 'text/html; charset=utf-8',
    'content-length': Buffer.byteLength(body),
    'cache-control': 'no-store',
    'x-content-type-options': 'nosniff',
  });
  res.end(req.method === 'HEAD' ? undefined : body);
}

function logRequest(method, pathname, status, startedHr) {
  const ms = Number(process.hrtime.bigint() - startedHr) / 1e6;
  // Only method, path, status, duration. Never bodies, tokens, or headers.
  console.log(`[relay] ${method} ${pathname} ${status} ${ms.toFixed(1)}ms`);
}

// ------------------------------------------------------------ body handling

function readBody(req) {
  return new Promise((resolve, reject) => {
    const declared = Number(req.headers['content-length']);
    if (Number.isFinite(declared) && declared > MAX_BODY_BYTES) {
      req.resume();
      reject(relayError('too_large'));
      return;
    }

    const chunks = [];
    let size = 0;
    let settled = false;

    const settle = (fn, value) => {
      if (settled) return;
      settled = true;
      fn(value);
    };

    req.on('data', (chunk) => {
      if (settled) return;
      size += chunk.length;
      if (size > MAX_BODY_BYTES) {
        settle(reject, relayError('too_large'));
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => settle(resolve, Buffer.concat(chunks).toString('utf8')));
    req.on('error', () => settle(reject, relayError('bad_request')));
    req.on('aborted', () => settle(reject, relayError('bad_request')));
  });
}

function forwardableRequestHeaders(req) {
  const out = {};
  for (const [key, value] of Object.entries(req.headers)) {
    if (REQUEST_STRIP.has(key)) continue;
    if (value === undefined) continue;
    out[key] = Array.isArray(value) ? value.join(', ') : String(value);
  }
  return out;
}

// ------------------------------------------------------------- tunnel layer

function failOne(id, code) {
  const entry = pending.get(id);
  if (!entry) return;
  pending.delete(id);
  clearTimeout(entry.timer);
  entry.reject(relayError(code));
}

/** Fail only the requests that were in flight on this socket. */
function failPendingFor(ws, code) {
  for (const [id, entry] of pending) {
    if (entry.ws !== ws) continue;
    pending.delete(id);
    clearTimeout(entry.timer);
    entry.reject(relayError(code));
  }
}

function failAllPending(code) {
  for (const [id, entry] of pending) {
    pending.delete(id);
    clearTimeout(entry.timer);
    entry.reject(relayError(code));
  }
}

function forwardToPhone(ws, frame) {
  return new Promise((resolve, reject) => {
    const id = crypto.randomUUID();
    const entry = { resolve, reject, timer: null, ws };

    entry.timer = setTimeout(() => {
      if (!pending.has(id)) return;
      pending.delete(id);
      reject(relayError('timeout'));
    }, REQUEST_TIMEOUT_MS);
    if (typeof entry.timer.unref === 'function') entry.timer.unref();

    pending.set(id, entry);

    const payload = JSON.stringify({
      type: 'req',
      id,
      method: frame.method,
      path: frame.path,
      headers: frame.headers,
      body: frame.body,
    });

    try {
      ws.send(payload, (err) => {
        if (err) failOne(id, 'socket_error');
      });
    } catch {
      failOne(id, 'socket_error');
    }
  });
}

function normalizeResponse(frame) {
  const status = Number.isInteger(frame.status) && frame.status >= 100 && frame.status <= 599
    ? frame.status
    : 502;

  let headers = {};
  if (frame.headers && typeof frame.headers === 'object' && !Array.isArray(frame.headers)) {
    for (const [key, value] of Object.entries(frame.headers)) {
      const lower = key.toLowerCase();
      if (HOP_BY_HOP.has(lower) || lower === 'content-length' || lower === 'transfer-encoding') continue;
      if (!/^[A-Za-z0-9!#$%&'*+\-.^_`|~]+$/.test(key)) continue;
      if (value === undefined || value === null) continue;
      headers[key] = value;
    }
  }

  let body = frame.body;
  if (body === undefined || body === null) body = '';
  else if (typeof body !== 'string') body = JSON.stringify(body);

  return { status, headers, body };
}

function writeProxyResponse(res, frame) {
  const { status, headers, body } = normalizeResponse(frame);
  if (res.headersSent) {
    res.end();
    return;
  }
  res.writeHead(status, headers);
  res.end(body);
}

function handlePhoneFrame(ws, raw) {
  let text;
  if (typeof raw === 'string') text = raw;
  else if (Array.isArray(raw)) text = Buffer.concat(raw).toString('utf8');
  else text = Buffer.from(raw).toString('utf8');

  let msg;
  try {
    msg = JSON.parse(text);
  } catch {
    return;
  }
  if (!msg || typeof msg !== 'object' || typeof msg.type !== 'string') return;

  switch (msg.type) {
    case 'hello': {
      if (phone.ws !== ws) return;
      phone.version = typeof msg.version === 'string' ? msg.version.slice(0, 64) : null;
      phone.connectedAt = Date.now();
      return;
    }
    case 'pong': {
      ws.missedPongs = 0;
      return;
    }
    case 'ping': {
      try {
        ws.send('{"type":"pong"}');
      } catch {
        /* socket already gone; close handler cleans up */
      }
      return;
    }
    case 'res': {
      if (typeof msg.id !== 'string') return;
      const entry = pending.get(msg.id);
      if (!entry) return;
      pending.delete(msg.id);
      clearTimeout(entry.timer);
      entry.resolve(msg);
      return;
    }
    default:
      return; // unknown frame types are ignored
  }
}

function attachPhone(ws) {
  const previous = phone.ws;
  if (previous && previous !== ws) {
    try {
      previous.close(CLOSE_REPLACED, 'replaced');
    } catch {
      /* ignore */
    }
    // Give the old socket a moment, then make sure it is really gone.
    const previousTimer = setTimeout(() => {
      if (previous.readyState !== WebSocket.CLOSED) previous.terminate();
    }, 2000);
    if (typeof previousTimer.unref === 'function') previousTimer.unref();
  }

  phone.ws = ws;
  phone.version = null;
  phone.connectedAt = Date.now();

  ws.missedPongs = 0;
  const pingTimer = setInterval(() => {
    if (ws.readyState !== WebSocket.OPEN) return;
    if (ws.missedPongs >= MAX_MISSED_PONGS) {
      ws.terminate();
      return;
    }
    ws.missedPongs += 1;
    try {
      ws.send('{"type":"ping"}');
    } catch {
      ws.terminate();
    }
  }, PING_INTERVAL_MS);
  if (typeof pingTimer.unref === 'function') pingTimer.unref();

  ws.on('message', (data) => handlePhoneFrame(ws, data));
  ws.on('error', () => {
    /* close/error handlers below own cleanup */
  });
  ws.on('close', () => {
    clearInterval(pingTimer);
    failPendingFor(ws, 'offline');
    if (phone.ws === ws) {
      phone.ws = null;
      phone.version = null;
      phone.connectedAt = null;
    }
  });
}

const wss = new WebSocketServer({
  noServer: true,
  perMessageDeflate: false,
  maxPayload: 4 * MAX_BODY_BYTES,
});

// ---------------------------------------------------------------- HTTP layer

function handleHealth(req, res) {
  sendJson(res, 200, {
    ok: true,
    service: SERVICE,
    version: VERSION,
    phoneConnected: isPhoneConnected(),
    phoneVersion: phone.version,
    uptimeSeconds: uptimeSeconds(),
  });
}

function handleIndex(req, res) {
  const connected = isPhoneConnected();
  sendJson(res, 200, {
    ok: true,
    service: SERVICE,
    version: VERSION,
    uptimeSeconds: uptimeSeconds(),
    publicUrl: PUBLIC_URL,
    endpoints: {
      health: `${PUBLIC_URL}/health`,
      agentApi: `${PUBLIC_URL}/v1`,
      mt5Bridge: `${PUBLIC_URL}/mt5`,
      tunnel: `${PUBLIC_URL.replace(/^http/, 'ws')}${TUNNEL_PATH}`,
    },
    phone: {
      connected,
      version: phone.version,
      connectedForSeconds: connected && phone.connectedAt
        ? Math.floor((Date.now() - phone.connectedAt) / 1000)
        : null,
    },
    phoneTargets: {
      agentApiPort: AGENT_TARGET_PORT,
      mt5BridgePort: BRIDGE_TARGET_PORT,
    },
    limits: {
      requestTimeoutSeconds: REQUEST_TIMEOUT_MS / 1000,
      maxBodyBytes: MAX_BODY_BYTES,
    },
  });
}

async function handleProxy(req, res, { path, extraStrip }) {
  if (!isPhoneConnected()) {
    sendJson(res, 503, { ok: false, error: 'phone_offline' });
    return;
  }

  let body;
  try {
    body = await readBody(req);
  } catch (err) {
    if (err.code === 'too_large') {
      res.setHeader('connection', 'close');
      sendJson(res, 413, { ok: false, error: 'payload_too_large' });
      return;
    }
    sendJson(res, 400, { ok: false, error: 'bad_request' });
    return;
  }

  const headers = forwardableRequestHeaders(req);
  for (const name of extraStrip) delete headers[name];

  const ws = phone.ws;
  if (!ws || ws.readyState !== WebSocket.OPEN) {
    sendJson(res, 503, { ok: false, error: 'phone_offline' });
    return;
  }

  try {
    const frame = await forwardToPhone(ws, {
      method: req.method,
      path,
      headers,
      body,
    });
    writeProxyResponse(res, frame);
  } catch (err) {
    if (err.code === 'timeout') {
      sendJson(res, 504, { ok: false, error: 'phone_timeout' });
      return;
    }
    sendJson(res, 503, { ok: false, error: 'phone_offline' });
  }
}

async function route(req, res) {
  const startedHr = process.hrtime.bigint();
  let logged = false;
  const log = () => {
    if (logged) return;
    logged = true;
    const pathname = String(req.url || '/').split('?')[0];
    logRequest(req.method, pathname, res.statusCode, startedHr);
  };
  res.on('finish', log);
  res.on('close', log);

  let url;
  try {
    url = new URL(req.url || '/', 'http://relay.invalid');
  } catch {
    sendJson(res, 400, { ok: false, error: 'bad_request' });
    return;
  }

  const pathname = url.pathname;

  if (pathname === '/health' && (req.method === 'GET' || req.method === 'HEAD')) {
    handleHealth(req, res);
    return;
  }

  if (pathname === '/' && (req.method === 'GET' || req.method === 'HEAD')) {
    const accept = req.headers.accept;
    const acceptHeader = Array.isArray(accept) ? accept.join(',') : String(accept || '');
    if (acceptHeader.toLowerCase().includes('text/html')) {
      sendHtml(req, res);
      return;
    }
    handleIndex(req, res);
    return;
  }

  if (pathname === '/home' && (req.method === 'GET' || req.method === 'HEAD')) {
    sendHtml(req, res);
    return;
  }

  if (pathname === '/v1' || pathname.startsWith('/v1/')) {
    // Full original path and query, unchanged. Credentials are passthrough:
    // the phone's agent API is the only authority on them.
    await handleProxy(req, res, {
      path: `${pathname}${url.search}`,
      extraStrip: [],
    });
    return;
  }

  if (pathname === '/mt5' || pathname.startsWith('/mt5/')) {
    const provided = req.headers['x-api-key'];
    const supplied = Array.isArray(provided) ? provided[0] : provided;
    if (!BRIDGE_TOKEN || !safeEqual(supplied, BRIDGE_TOKEN)) {
      sendJson(res, 401, { ok: false, error: 'unauthorized' });
      return;
    }
    const stripped = pathname.slice('/mt5'.length) || '/';
    await handleProxy(req, res, {
      path: `${stripped}${url.search}`,
      extraStrip: ['x-api-key'],
    });
    return;
  }

  sendJson(res, 404, { ok: false, error: 'not_found' });
}

const server = http.createServer((req, res) => {
  route(req, res).catch(() => {
    if (!res.headersSent) sendJson(res, 500, { ok: false, error: 'relay_error' });
    else res.end();
  });
});

server.on('error', (err) => {
  // A failure to bind must be loud: staying alive without a listener would
  // look healthy to the platform while serving nothing.
  if (err && (err.code === 'EADDRINUSE' || err.code === 'EACCES')) {
    console.error(`[relay] cannot listen on :${PORT} (${err.code})`);
    process.exit(1);
    return;
  }
  console.error(`[relay] server error ${err && err.code ? err.code : ''}`.trim());
});

server.on('clientError', (err, socket) => {
  if (socket.writable && !socket.destroyed) {
    socket.end('HTTP/1.1 400 Bad Request\r\nConnection: close\r\n\r\n');
  } else {
    socket.destroy();
  }
});

// ------------------------------------------------------------ WS upgrade

server.on('upgrade', (req, socket, head) => {
  let url;
  try {
    url = new URL(req.url || '/', 'http://relay.invalid');
  } catch {
    socket.destroy();
    return;
  }

  if (url.pathname !== TUNNEL_PATH) {
    socket.end('HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n');
    return;
  }

  const bearer = bearerFrom(req.headers.authorization);
  const queryToken = url.searchParams.get('token') || '';
  const authorized = RELAY_TOKEN.length > 0
    && (safeEqual(bearer, RELAY_TOKEN) || safeEqual(queryToken, RELAY_TOKEN));

  if (!authorized) {
    socket.end('HTTP/1.1 401 Unauthorized\r\nConnection: close\r\n\r\n');
    return;
  }

  wss.handleUpgrade(req, socket, head, (ws) => {
    attachPhone(ws);
  });
});

wss.on('error', () => {
  /* keep serving HTTP; a broken tunnel must not kill the relay */
});

// ---------------------------------------------------------------- lifecycle

let shuttingDown = false;

function shutdown(signal) {
  if (shuttingDown) return;
  shuttingDown = true;
  console.log(`[relay] ${signal} received, shutting down`);

  failAllPending('offline');

  try {
    server.close(() => process.exit(0));
  } catch {
    process.exit(0);
  }

  if (typeof server.closeIdleConnections === 'function') server.closeIdleConnections();

  if (phone.ws) {
    try {
      phone.ws.close(1001, 'server_shutdown');
    } catch {
      /* ignore */
    }
  }

  const force = setTimeout(() => {
    if (typeof server.closeAllConnections === 'function') server.closeAllConnections();
    process.exit(0);
  }, 5000);
  if (typeof force.unref === 'function') force.unref();
}

process.on('SIGTERM', () => shutdown('SIGTERM'));
process.on('SIGINT', () => shutdown('SIGINT'));

// Never let a stray rejection take the relay down.
process.on('uncaughtException', (err) => {
  console.error(`[relay] uncaught ${err && err.name ? err.name : 'Error'}`);
});
process.on('unhandledRejection', (err) => {
  const name = err && err.name ? err.name : typeof err;
  console.error(`[relay] unhandled rejection ${name}`);
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`[relay] ${SERVICE} ${VERSION} listening on :${PORT}`);
  if (!RELAY_TOKEN) console.error('[relay] RELAY_TOKEN is not set: tunnel connections will be refused');
  if (!BRIDGE_TOKEN) console.error('[relay] BRIDGE_TOKEN is not set: /mt5 requests will be refused');
});

module.exports = { server };
