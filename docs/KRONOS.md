# Kronos AI Forecast

CrimsonDesk integrates [Kronos](https://github.com/shiyu-coder/Kronos)-style K-line foundation models as an optional AI forecast layer. The Android app displays a probabilistic forecast overlay on the Charts tab, exposes it through the Agent API, optionally feeds a forecast bias filter to the MT5 EA (`InpKronosBias`), and tracks historical forecast accuracy.

## Architecture

```
MT5 terminal / EA (MT5Control.mq5)
        │  /api/state bars + /api/commands (kronos object)
        ▼
Android app (CrimsonDesk)
  ├─ KronosConfig  ── resolved URL + token (prefs → BuildConfig → default)
  ├─ KronosClient  ── OkHttp POST /forecast, GET /health
  ├─ KronosStore   ── state flow, persistence, accuracy tracker
  ├─ ChartsScreen  ── forecast overlay, controls, auto-refresh
  └─ AgentApiServer ── GET /v1/kronos/forecast, /v1/kronos/accuracy
        │  HTTPS (Authorization: Bearer <KRONOS_TOKEN>)
        ▼
Render Python FastAPI service (repo: kronos/)
  ├─ server.py     ── FastAPI app, /health, /forecast, CORS
  ├─ core.py       ── dependency-free validation/band/bias/confidence
  └─ model/        ── vendored Kronos-mini model code (MIT)
        ▼
NeoQuasar/Kronos-mini + NeoQuasar/Kronos-Tokenizer-2k (Hugging Face)
```

## Render service API

Base URL: `https://crimsondesk-kronos.onrender.com`

### `GET /health`

Non-blocking liveness check. Reports whether the model is loaded or still loading in the background (`model_loaded`, `model_loading`, status).

### `POST /forecast`

Request body:

```json
{
  "symbol": "EURUSD",
  "timeframe": "M15",
  "bars": [{"t": 1766000000000, "o": 1.0810, "h": 1.0815, "l": 1.0808, "c": 1.0812, "v": 842}],
  "pred_len": 24,
  "sample_count": 3,
  "paths": 3,
  "T": 1.0,
  "top_p": 0.9
}
```

- Minimum 32 bars (`KRONOS_MIN_BARS`); up to 512 bars are used (lookback clamped to max 512).
- `pred_len` 1..120 (default 24), `sample_count` 1..8 (default 3), `paths` 0..5 (default 3, 0 treated as 1), `T` 0.1..2.0, `top_p` 0.1..1.0.
- Bar timestamps must be positive and strictly increasing. Prices must be finite, positive, non-zero, and OHLC-consistent enough for validation (`o,h,l,c`). Missing fields, NaN/zero/negative prices, non-monotonic timestamps or malformed JSON return HTTP 400.
- Timeframe interval is inferred from the last two timestamps (fallback 15m) to stamp future forecast timestamps.
- Optional auth: when the service has `KRONOS_TOKEN` set, requests must send `Authorization: Bearer <token>` or `X-API-Key: <token>`.

Success response (HTTP 200):

```json
{
  "forecast": [{"t": 1766000900000, "o": 1.0812, "h": 1.0817, "l": 1.0810, "c": 1.0815, "v": 0}],
  "band": [{"t": 1766000900000, "lo": 1.0796, "hi": 1.0834}],
  "last_close": 1.0812,
  "expected_change_pct": 0.14,
  "bias": "bullish",
  "confidence": 0.62,
  "model": "NeoQuasar/Kronos-mini",
  "generated_at": 1766000000000,
  "elapsed_ms": 1820
}
```

- `band` is the p10/p90 close range across sampled paths for each forecast bar.
- `expected_change_pct` is the expected percent change from `last_close` to the final forecast close.
- `bias`: `bullish` when `expected_change_pct >= +0.05`, `bearish` when `<= -0.05`, otherwise `neutral`.
- `confidence` is 0..1, derived from sample agreement/band tightness.

Errors:

- HTTP 400: validation error with `{"ok":false,"error":"..."}`.
- HTTP 500: `{"ok":false,"error":"inference_failed","detail":"..."}`.
- HTTP 503: `{"ok":false,"error":"model_loading"}` when the model has not finished loading within the wait timeout. Retry after a short delay.

## Environment variables (Render)

| Variable | Purpose | Default / notes |
| --- | --- | --- |
| `KRONOS_TOKEN` | Shared bearer token required by `/forecast` (when set) | Set as a Render secret and as the GitHub secret `CRIMSON_KRONOS_TOKEN`. Never commit. |
| `KRONOS_MODEL` | Hugging Face model id | `NeoQuasar/Kronos-mini` |
| `KRONOS_TOKENIZER` | Tokenizer id | `NeoQuasar/Kronos-Tokenizer-2k` |
| `KRONOS_MAX_CONTEXT` | Max context length | `512` |
| `KRONOS_MODEL_WAIT_SECONDS` | Seconds `/forecast` waits for background model load before returning 503 | `20` |
| `KRONOS_PATH_BUDGET_SECONDS` | Extra Monte Carlo path time budget beyond the first path | `25` |
| `PYTHON_VERSION` | Render Python version | `3.11.9` |

The service is CPU-only: `kronos/requirements.txt` pins `torch==2.5.1+cpu` from `https://download.pytorch.org/whl/cpu` along with FastAPI, Uvicorn, NumPy, pandas, einops, huggingface_hub, safetensors and tqdm.

## Deployment (Render)

- Service: `crimsondesk-kronos` (id `srv-dckj3fl6e07s7388cd3g`), branch `main`, root directory `kronos`, auto-deploy on push.
- Start command runs `uvicorn server:app --host 0.0.0.0 --port $PORT`.
- Public URL: `https://crimsondesk-kronos.onrender.com`.
- Secrets live only in Render env (`KRONOS_TOKEN`) and CI env/secrets (`CRIMSON_KRONOS_URL`, `CRIMSON_KRONOS_TOKEN`). Never hardcode the token in source, docs, or logs.

## Model information

- Model: `NeoQuasar/Kronos-mini` (K-line foundation model), tokenizer `NeoQuasar/Kronos-Tokenizer-2k`.
- Vendored model source lives in `kronos/model/` with its MIT license (`kronos/LICENSE`).
- CPU inference, lazy-loaded in a background thread at startup to keep `/health` responsive.
- Forecasts are statistical projections from recent OHLCV bars, not financial advice. Accuracy depends on symbol, timeframe, regime, and volatility; treat overlay projections as decision support only.

## Limits and cold starts

- Minimum 32 bars, lookback capped at 512 bars; `pred_len` 1..120; `sample_count` 1..8.
- Render free instances spin down when idle. The first `/forecast` after a cold start can take tens of seconds while the model is loaded; if loading exceeds the wait timeout the service returns HTTP 503 `model_loading` and the app surfaces a retry hint. Subsequent requests are fast.
- Android client timeouts: connect 15 s, read 150 s, call 155 s.
- Charts tab auto-refresh runs at most once per closed bar (about 5 s debounce when a new bar opens), only while Charts is composed/visible and online, with no overlapping requests; manual Forecast always works.
- No automatic forecast is requested at app startup.

## Accuracy tracker

Forecasts are stored in `filesDir/kronos_forecasts.json` (capped at 300 records, atomic write via temp file rename). Each record contains:

```json
{
  "id": "...",
  "symbol": "EURUSD",
  "timeframe": "M15",
  "anchor_t": 1766000700000,
  "last_close": 1.0812,
  "pred_len": 24,
  "bias": "bullish",
  "expected_change_pct": 0.14,
  "confidence": 0.62,
  "generated_at": 1766000000000,
  "targets": [{"t": 1766000900000, "close": 1.0815}],
  "outcomes": [
    {
      "target_t": 1766000900000,
      "actual_close": 1.0817,
      "predicted_close": 1.0815,
      "direction_hit": true,
      "abs_error_pct": 0.0185,
      "evaluated_at": 1766001800000
    }
  ]
}
```

Evaluation rules:

- On chart/bar updates, each stored forecast target `t` is evaluated only when a realized bar at `t` exists and that bar is closed: the last (still-forming) bar is excluded, i.e. `t + interval <= maxBarT` where `maxBarT` is the last bar's open time and the interval is the bar period.
- Already-evaluated target times are skipped (idempotent; at most one outcome per `(forecast, target_t)`).
- Direction: compare predicted close vs forecast's `last_close`, and actual close vs forecast's `last_close`. Tiny realized or predicted moves below 0.01% are counted separately/ignored for directional hit; otherwise `direction_hit` is true when signs agree.
- Absolute error percent: `|predicted_close - actual_close| / actual_close * 100`.
- Stats per `(symbol, timeframe)`: `evaluated` (outcome count), `direction_hit_rate` (0..100%, excluding ignored tiny moves), `mae_pct` (mean absolute error percent across outcomes), `updated_at` (epoch ms).
- Shown on Charts near the Kronos badge and exposed at `GET /v1/kronos/accuracy`.

## MT5 EA `InpKronosBias` filter

Inputs added to `MT5Control.mq5` (EA version `1.1.3`):

- `input bool InpKronosBias = false;` — opt-in entry filter, OFF by default.
- `input double InpKronosMinConfidence = 55.0;` — minimum confidence percent (confidence × 100).

Data flow: when the Android app has a fresh forecast for the active/running bot's symbol and timeframe, `GET /api/commands` (and `/mt5/api/commands`) includes:

```json
"kronos": {
  "symbol": "EURUSD",
  "timeframe": "M15",
  "bias": "bullish",
  "confidence": 0.62,
  "expected_change_pct": 0.14,
  "generated_at": 1766000000000
}
```

The EA parses this object from the fetched command JSON. Missing, `null`, or malformed `kronos` leaves the previous global forecast intact; freshness is always evaluated at entry time using `EpochMsNow() - generated_at`.

Entry filter semantics (new entries only; closing, kill-switch, pause and risk guards are unchanged):

- Symbol must match the EA's `g_symbol` case-insensitively. Mismatch blocks new entries.
- Timeframe must match the EA signal timeframe (`InpTimeframe`, resolving `PERIOD_CURRENT` to `_Period`). A forecast for the same symbol but another timeframe (for example H1 forecast on an M15 bot) is treated as mismatched and blocks new entries.
- Freshness limit = `max(3 hours, 2 × timeframe period)`, capped at 24 hours. Stale forecasts block new entries.
- Confidence gate: `confidence × 100 < InpKronosMinConfidence` blocks new entries.
- `bullish` bias blocks sell entries only; `bearish` blocks buy entries only; `neutral` allows both.
- Missing, malformed, mismatched, stale or low-confidence forecast while enabled blocks all new entries.
- Once a non-blocking forecast passes, entries proceed normally through the existing spread/signal/risk checks.
- Existing positions and all closes are unaffected.
- `Print` logs the filter state/reason once per state change (not every tick).

State JSON from the EA includes:

```json
"ea": { "...": "..." },
"kronos": {
  "enabled": true,
  "bias": "bullish",
  "confidence": 0.62,
  "blocked_side": "sell",
  "fresh": true
}
```

`blocked_side` is `sell`, `buy`, or `none`. When disabled, `enabled` is false and `blocked_side` is `none`.

Bot templates include `InpKronosBias=false` and `InpKronosMinConfidence=55.0` defaults so existing bots behave exactly as before unless opted in.
