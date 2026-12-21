# CrimsonDesk Relay — public endpoints for agent API and MT5 bridge

## Why

The phone sits behind carrier NAT (CGNAT). Nothing on the internet can dial into
`127.0.0.1:8766` (agent API) or `127.0.0.1:8765` (MT5 bridge). Cloud agents and
remote MT5 terminals therefore cannot reach them.

The phone must dial **out**. A small Node service on Render holds one persistent
WebSocket per phone and turns public HTTPS requests into frames on that socket.

```
cloud AI agent ──HTTPS──┐
                        ├──► Render relay ──WSS(outbound)──► phone ──► 127.0.0.1:8766 (agent API)
MT5 EA ──HTTPS──────────┘                                        └──► 127.0.0.1:8765 (bridge)
```

The phone stays the source of truth: it executes every request locally and
returns the response through the same socket.

## Fixed endpoints

| Thing | Value |
|---|---|
| Relay base URL | `https://crimsondesk-relay.onrender.com` |
| Render service id | `srv-dcjooau1egvs73cd0ung` |
| Repo / rootDir | `johnnie-code/winlator-app` / `relay` |
| Agent API public base | `https://crimsondesk-relay.onrender.com/v1` |
| MT5 bridge public base | `https://crimsondesk-relay.onrender.com/mt5` |

## Secrets (Render env vars)

| Key | Purpose |
|---|---|
| `RELAY_TOKEN` | Authenticates the phone's tunnel WebSocket. Never public. |
| `BRIDGE_TOKEN` | Required `X-API-Key` on `/mt5/*`. Shared with the EA. |
| `PUBLIC_URL` | Self reference, used in `/` index and health payload. |

The Agent API keeps its own on-device bearer token. The relay does not validate
`/v1/*` credentials; it forwards them and the phone rejects bad ones.

## Relay HTTP surface (Render)

| Route | Auth | Behaviour |
|---|---|---|
| `GET /health` | none | `{ok, service, version, phoneConnected, phoneVersion, uptimeSeconds}` |
| `GET /` | none | JSON index of public bases and status |
| `ALL /v1/*` | passthrough | Forward to phone `8766` with path unchanged |
| `ALL /mt5/*` | `X-API-Key: $BRIDGE_TOKEN` | Strip `/mt5`, forward to phone `8765` |
| `GET /tunnel` (Upgrade) | `Authorization: Bearer $RELAY_TOKEN` | Phone socket |

Rules:
- No phone connected → `503 {"ok":false,"error":"phone_offline"}`.
- Per-request timeout 15 s → `504 {"ok":false,"error":"phone_timeout"}`.
- Body limit 1 MiB → `413`.
- Never log bodies, tokens, or headers; log method, path, status, duration.
- A newer tunnel connection replaces the older one (close old with 4000).

## Tunnel protocol (JSON text frames)

Phone → relay on open:
```json
{"type":"hello","device":"crimsondesk","version":"11.3.17"}
```

Relay → phone:
```json
{"type":"req","id":"<uuid>","method":"GET","path":"/api/state",
 "headers":{"content-type":"application/json"},"body":"<utf8 string>"}
```

Phone → relay:
```json
{"type":"res","id":"<uuid>","status":200,
 "headers":{"content-type":"application/json"},"body":"<utf8 string>"}
```

Both directions may send `{"type":"ping"}` / `{"type":"pong"}`. Relay pings
every 20 s and drops a socket that misses two pongs.

`path` for `/mt5/*` traffic is already stripped of the `/mt5` prefix and keeps
its query string. `path` for `/v1/*` is the full original path and query.

## Android side

- `RelayClient.kt` owns the outbound socket and the local dispatch:
  - `GET/POST /api/*`, `/heartbeat` → `127.0.0.1:8765`
  - everything else → `127.0.0.1:8766`
- Backoff: 2 s, 5 s, 10 s, 20 s, 40 s, 60 s cap, ±20 % jitter. Reconnect
  forever while `BridgeService` runs.
- `RelayStatus(configured, enabled, connected, publicUrl, lastError, lastSeenAt)`
  exposed as `StateFlow` for the UI.
- Config resolution order: SharedPreferences → `BuildConfig` defaults → empty.
  Defaults come from CI secrets, never committed to the repo.
- Started in `BridgeService.onCreate`, stopped in `onDestroy`.

## MT5 side

- `InpControlUrl` default becomes `https://crimsondesk-relay.onrender.com/mt5`.
- New `InpAuthToken` input; `HttpRequestRaw` sends `X-API-Key: <token>`.
- `Mt5WebRequestAllowlist` adds the relay origin
  (`https://crimsondesk-relay.onrender.com`) alongside the loopback entry.
- `BotStore` injects both `InpControlUrl` and `InpAuthToken` into presets.
- Loopback `http://127.0.0.1:8765` stays supported as a fallback.

## Failure modes to handle

| Symptom | Cause | Handling |
|---|---|---|
| `phone_offline` | app killed / tunnel down | UI shows "Relay offline", bridge keeps retrying |
| 4014 on EA | URL not allowlisted | patcher adds relay origin on next terminal start |
| 401 on `/v1/*` | wrong agent token | phone returns its normal 401 body |
| 503 after 15 min idle | free plan spin-down | tunnel keeps it warm; first request may take ~30 s |
