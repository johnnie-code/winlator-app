# CrimsonDesk relay

Public front door for the CrimsonDesk agent API (`:8766`) and MT5 bridge
(`:8765`) on the phone. The phone sits behind carrier NAT, so it dials **out**
and the relay turns public HTTPS requests into frames on that one socket.

Binding contract: [`../docs/RELAY_ARCHITECTURE.md`](../docs/RELAY_ARCHITECTURE.md).

```
cloud AI agent ──HTTPS──┐
                        ├──► relay (this service) ──WSS(outbound)──► phone ──► 127.0.0.1:8766
MT5 EA ──HTTPS──────────┘                                            └──────► 127.0.0.1:8765
```

The phone stays the source of truth: it executes every request locally and
returns the response over the same socket. **The relay never dials the phone.**
`127.0.0.1:8765` / `8766` are not reachable from here; the port env vars below
are informational only.

## Files

| File | Purpose |
|---|---|
| `server.js` | The whole service: HTTP router, `/tunnel` WebSocket, frame protocol, proxy |
| `smoke.js` | Self-contained test: fake phone over a real tunnel, no external services |
| `package.json` | `ws` is the only dependency |

## Environment

| Variable | Default | Purpose |
|---|---|---|
| `PORT` | `8080` | HTTP listen port (Render injects this) |
| `RELAY_TOKEN` | — | Bearer token the phone presents on `/tunnel`. **Required**; unset means every tunnel is refused. |
| `BRIDGE_TOKEN` | — | Required `X-API-Key` value for `/mt5/*`. **Required**; unset means every `/mt5` request is 401. |
| `PUBLIC_URL` | `https://crimsondesk-relay.onrender.com` | Self reference used in `GET /` and health links |
| `AGENT_TARGET_PORT` | `8766` | Reported in `GET /` for humans. The relay does not connect to it. |
| `BRIDGE_TARGET_PORT` | `8765` | Same: reported only, never dialled. |
| `REQUEST_TIMEOUT_MS` | `15000` | Per-request timeout. Only useful for testing the 504 path; production keeps 15 s. |

## HTTP surface

| Route | Auth | Behaviour |
|---|---|---|
| `GET /health` | none | `{ok, service, version, phoneConnected, phoneVersion, uptimeSeconds}` |
| `GET /` | none | JSON index: public bases, phone status, limits |
| `ALL /v1/*` | passthrough | Forwarded to the phone with path **and query unchanged**; the client's `Authorization` is forwarded and the phone decides |
| `ALL /mt5/*` | `X-API-Key: $BRIDGE_TOKEN` | `/mt5` prefix stripped, query kept, `X-API-Key` **not** forwarded to the phone |
| `GET /tunnel` (Upgrade) | `Authorization: Bearer $RELAY_TOKEN`, or `?token=` | The phone socket |

Errors, in contract wording:

| Case | Status | Body |
|---|---|---|
| No phone on the tunnel | `503` | `{"ok":false,"error":"phone_offline"}` |
| Phone did not answer in 15 s | `504` | `{"ok":false,"error":"phone_timeout"}` |
| Body over 1 MiB | `413` | `{"ok":false,"error":"payload_too_large"}` |
| Missing/wrong `X-API-Key` on `/mt5/*` | `401` | `{"ok":false,"error":"unauthorized"}` |
| Unknown path | `404` | `{"ok":false,"error":"not_found"}` |

A request already in flight when the tunnel drops fails fast with `503`
rather than waiting out the timeout.

## Tunnel protocol

JSON text frames. Phone → relay on open:

```json
{"type":"hello","device":"crimsondesk","version":"11.3.17"}
```

Relay → phone per public request:

```json
{"type":"req","id":"<uuid>","method":"GET","path":"/api/state",
 "headers":{"content-type":"application/json"},"body":"<utf8 string>"}
```

Phone → relay:

```json
{"type":"res","id":"<uuid>","status":200,
 "headers":{"content-type":"application/json"},"body":"<utf8 string>"}
```

Both sides may send `{"type":"ping"}` / `{"type":"pong"}`. The relay pings every
20 s and terminates a socket that misses two pongs (40 s of silence).

Details that matter when writing the phone side:

- Exactly **one** phone socket. A new `/tunnel` connection closes the previous
  one with code `4000`.
- `path` for `/v1/*` is the full original path plus query (`/v1/state?full=1`).
  The Android dispatcher sends those to `8766`.
- `path` for `/mt5/*` already has `/mt5` removed (`/mt5/api/health?probe=1` →
  `/api/health?probe=1`).
- Bodies are UTF-8 text in both directions. `content-length`,
  `content-encoding` and hop-by-hop headers are recomputed/removed by the relay;
  everything else (notably `authorization`, `content-type`) is passed through.
- Response headers named by the phone are copied to the public response minus
  hop-by-hop and `content-length`.

## Security notes

- `/tunnel` fails closed: with no `RELAY_TOKEN` set, every upgrade is 401.
- `/mt5` fails closed too: with no `BRIDGE_TOKEN`, every request is 401.
- Token comparison is constant-time (`crypto.timingSafeEqual`).
- The bridge key is stripped before the frame reaches the phone, so the key
  never lands in app logs or on-device state.
- Logging is method, path (no query string), status, duration — never bodies,
  tokens or headers. The smoke test asserts this.
- The process survives bad frames, unknown response ids and socket errors;
  `SIGTERM`/`SIGINT` drain in-flight work, close the tunnel with `1001` and
  exit 0 within 5 s.

## Local development

```bash
cd relay
npm install
RELAY_TOKEN=dev-token BRIDGE_TOKEN=dev-bridge PORT=8080 npm start
```

Without a phone you can still check the shell:

```bash
curl -s localhost:8080/health
curl -s localhost:8080/            # index
curl -s localhost:8080/v1/health   # 503 phone_offline
curl -s -H 'X-API-Key: dev-bridge' localhost:8080/mt5/api/health
```

## Smoke test

```bash
node relay/smoke.js      # or: cd relay && npm run smoke
```

It spawns `server.js` on a random port, opens a real WebSocket tunnel with the
right token, plays the phone (answers `req` frames with a canned response), and
asserts:

- `/health` is offline before the tunnel and connected with `phoneVersion` after `hello`
- a wrong tunnel token is rejected with 401
- `/v1/health` proxies the canned body; `Authorization` and `?query` arrive intact
- `POST` bodies arrive intact
- `/mt5/api/health` is 401 without/with a wrong key, 200 with the key, prefix
  stripped, `X-API-Key` absent on the phone side
- a >1 MiB body is 413
- a second tunnel closes the first with code 4000
- an unanswered request is 504
- closing the tunnel turns `/v1/*` into 503
- the log contains no tokens, bodies or query strings

No network access, no external services. Exit code 0 only if every check passes.

## Deploy (Render)

- Root directory: `relay`
- Build: `npm install`
- Start: `npm start`
- Health check path: `/health`
- Env: `RELAY_TOKEN`, `BRIDGE_TOKEN`, `PUBLIC_URL` (Render sets `PORT`)

Free instances spin down when idle; the phone's tunnel keeps it warm, but the
first request after a cold start can take ~30 s.

## Out of scope here

`/v1/*` credentials are **not** validated by the relay — the phone's agent API
is the only authority and returns its normal 401 body through the tunnel.
