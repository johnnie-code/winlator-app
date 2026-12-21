# CrimsonDesk Agent API

CrimsonDesk runs a token-protected local HTTP API so any AI assistant or automation agent can inspect the MT5 desk, manage saved accounts, build and backtest experts, and start or stop bots.

## Connection

| Item | Value |
| --- | --- |
| Public base (Render relay) | `https://crimsondesk-relay.onrender.com/v1` |
| On-device fallback | `http://127.0.0.1:8766` |
| LAN base URL | `http://<phone-ip>:8766` (optional, enable in app) |
| MT5 EA base (public) | `https://crimsondesk-relay.onrender.com/mt5` |
| Auth header | `Authorization: Bearer <token>` or `X-API-Key: <token>` |
| EA auth header | `X-API-Key: <bridge-token>` |
| Public route | `GET /v1/health` (no token required) |
| Discovery | `GET /v1/openapi.json` and `GET /v1/guide` |

The API is separate from the EA bridge on port `8765` and keeps running while the CrimsonDesk foreground service is alive. Generate or rotate the token in the app under **Agent Access**. Copy the ready-made agent prompt from that screen to give an agent the URL, token, and workflow.

Two paths reach the phone:

- **Public relay (Render).** The phone holds a WebSocket tunnel to `https://crimsondesk-relay.onrender.com`. Requests to `/v1/*` and `/mt5/*` are forwarded through it to the phone. No inbound port, LAN, or VPN is needed. The relay forwards credentials to the phone and does not validate them itself.
- **On-device / LAN.** `http://127.0.0.1:8766` from the phone itself, or `http://<phone-ip>:8766` when LAN access is enabled in the app.

When the phone app or its tunnel is down, relay routes return HTTP 503 with `{"ok":false,"error":"phone_offline"}`; if the phone does not answer in time the relay returns 504 with `phone_timeout`. Enable the relay in **Agent Access → Public relay (Render)** and set the relay and bridge tokens there.

The Render API key that was previously pasted into chat is compromised and must be rotated in Render. It is not used by this local API.

## Quick checks

```bash
PUBLIC=https://crimsondesk-relay.onrender.com
BASE=http://127.0.0.1:8766
TOKEN=<your-token>
BRIDGE_TOKEN=<your-bridge-token>

# Public relay (needs the phone tunnel up)
curl -s $PUBLIC/health
curl -s $PUBLIC/v1/health
curl -s -H "Authorization: Bearer $TOKEN" $PUBLIC/v1/status
curl -s -H "X-API-Key: $BRIDGE_TOKEN" $PUBLIC/mt5/api/health

# On-device fallback
curl -s $BASE/v1/health
curl -s -H "Authorization: Bearer $TOKEN" $BASE/v1/status
curl -s -H "Authorization: Bearer $TOKEN" $BASE/v1/guide
```

## Routes

### Status and state

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/v1/health` | Public service and version check |
| GET | `/v1/openapi.json` | OpenAPI 3.1 document |
| GET | `/v1/guide` | Markdown guide for agents |
| GET | `/v1/status` | Runtime, EA, active bot, active account, VPS summary |
| GET | `/v1/state?full=1` | Live EA snapshot, positions, quotes, flags, price alerts, recent events |

### Accounts

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/v1/accounts` | Saved broker profiles and active account |
| POST | `/v1/accounts` | Add or update a saved profile (`name`, `login`, `password`, `server`) |
| POST | `/v1/accounts/switch` | Switch active profile by `id` or `login` + `server` |
| DELETE | `/v1/accounts/{id}` | Remove a saved profile |

### Bots

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/v1/bots` | Built-in templates, saved bots, active run |
| POST | `/v1/bots` | Create a bot instance (`templateId` or `expertName`, `name`, `symbol`, `period`, `params`, `accountId`) |
| GET | `/v1/bots/{id}` | Read a saved bot |
| PUT / PATCH | `/v1/bots/{id}` | Update a saved bot |
| DELETE | `/v1/bots/{id}` | Delete a saved bot |
| POST | `/v1/bots/{id}/start` | Save overrides, compile if needed, and attach the bot |
| POST | `/v1/bots/{id}/stop` | Stop the active bot and pause new entries |
| POST | `/v1/bots/stop` | Stop the active bot |

Built-in templates: `crimson_trend`, `crimson_breakout`, `crimson_reversion`, `crimson_scalper`. Any bot can instead reference a compiled custom expert (`templateId: "custom"`, `expertName`).

### Experts and jobs

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/v1/experts` | Built-in and custom experts in the MT5 library |
| PUT | `/v1/experts/{name}` | Upload or replace MQL5 source (`source`, or JSON `mq5`/`source`) |
| POST | `/v1/experts/{name}/compile` | Queue a MetaEditor compile job |
| POST | `/v1/experts/{name}/backtest` | Queue a Strategy Tester backtest |
| POST | `/v1/backtests` | Alternate backtest route (`expert` in body) |
| GET | `/v1/jobs` | List recent jobs |
| GET | `/v1/jobs/{id}` | Poll job status, logs, and report |

### Control and notifications

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/v1/control/pause` | Pause or resume new entries |
| POST | `/v1/control/kill-switch` | Engage or release the kill switch |
| POST | `/v1/control/close-all` | Close every open position |
| GET | `/v1/notifications` | Alert inbox since a notification `id` |
| POST | `/v1/notifications/test` | Send a test notification |
| GET | `/v1/events` | Alias of the notification feed |

## Example: create and start a bot

```bash
curl -s -X POST $BASE/v1/bots \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{
    "id": "eurusd_trend",
    "templateId": "crimson_trend",
    "name": "EURUSD Trend",
    "symbol": "EURUSD",
    "period": "M15",
    "params": {"InpLot": "0.01", "InpRiskPercent": "1.0"}
  }'

curl -s -X POST $BASE/v1/bots/eurusd_trend/start \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{}'
```

## Example: upload, compile, backtest, and poll

```bash
curl -s -X PUT $BASE/v1/experts/MyExpert \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d @my_expert.json

curl -s -X POST $BASE/v1/experts/MyExpert/compile \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{}'

curl -s -X POST $BASE/v1/experts/MyExpert/backtest \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"symbol":"EURUSD","period":"M15","from":"2025-01-01","to":"2025-06-01","deposit":"10000"}'

curl -s -H "Authorization: Bearer $TOKEN" $BASE/v1/jobs/<job-id>
```

## Notes

- The server binds `127.0.0.1` by default. Enabling LAN exposes it on the local network and requires the token on every protected route.
- Malformed JSON returns HTTP 400; missing or wrong tokens return 401; rate limiting returns 429.
- Relay routes return 503 `phone_offline` when the app or tunnel is down, and 504 `phone_timeout` when the phone does not answer in time.
- The `/mt5/*` bridge routes need `X-API-Key: <bridge-token>`; the `/v1/*` agent routes need the agent token.
- Bot presets are written as `KEY=VALUE` `.set` files to the detected MT5 data folder. The EA's control URL falls back to its default when the sanitizer removes an injected override.

## Charts (realtime candlesticks from the EA)

`GET /v1/chart?symbol=<broker-symbol>&timeframe=<M1|M5|M15|M30|H1|H4|D1>&count=<1..240>` sets the chart request sent to the MT5 EA through `GET /api/commands` (`"chart":{"symbol","timeframe","count"}`) and waits up to 3 s for a fresh `/api/state` push whose `chart` meta matches. All data comes from the EA's own terminal feed, so any broker symbol the terminal can select works (including Deriv synthetic indices).

Example:

```bash
curl -s -H "Authorization: Bearer $TOKEN" \
  "$BASE/v1/chart?symbol=EURUSD&timeframe=M15&count=120"
```

Response:

```json
{"ok":true,"symbol":"EURUSD","timeframe":"M15","bars":[{"t":1766000000000,"o":1.08123,"h":1.0819,"l":1.0808,"c":1.0815,"v":842}]}
```

- `symbol` defaults to the current chart selection or the EA symbol; `timeframe` defaults to the current selection (M15); `count` defaults to the current selection (160).
- Each bar is `{t,o,h,l,c,v}`: `t` is bar open time in epoch ms UTC, `v` is tick volume. The last bar is the still-forming bar and moves between pushes.
- HTTP 503 `{"ok":false,"error":"ea_offline"}` when the EA is offline or stops reporting during the wait; HTTP 504 `{"ok":false,"error":"chart_timeout"}` when the EA is online but no matching chart meta/bars arrive within 3 s (for example an older EA build that ignores the `chart` command).
- The same request is also persisted in the Android app and editable from the **Charts** tab (symbol and timeframe chips); `GET /v1/state?full=1` now includes `bars[].v` and the `snapshot.chart` meta object.
