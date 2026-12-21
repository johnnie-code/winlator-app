"""CrimsonDesk Kronos forecast service (FastAPI, CPU-only).

Run locally:
    uvicorn server:app --host 0.0.0.0 --port ${PORT:-8000}

Environment variables:
    KRONOS_TOKEN            shared bearer token (empty disables auth for local dev)
    KRONOS_MODEL            default NeoQuasar/Kronos-mini
    KRONOS_TOKENIZER        default NeoQuasar/Kronos-Tokenizer-2k
    KRONOS_MAX_CONTEXT      default 512
    KRONOS_MIN_BARS         default 32 (clamped to >= 16)
    KRONOS_PATH_BUDGET_SECONDS  soft budget for extra forecast paths (default 25)
    KRONOS_MODEL_WAIT_SECONDS   max request wait for cold model load (default 20)
"""
from __future__ import annotations

import hmac
import math
import os
import sys
import threading
import time
from typing import Any, Dict, List, Optional

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from core import (  # noqa: E402
    ValidationError,
    build_summary,
    compute_confidence,
    fallback_band,
    future_timestamps,
    infer_interval_ms,
    validate_forecast_request,
)

from fastapi import FastAPI, Request  # noqa: E402
from fastapi.exceptions import RequestValidationError  # noqa: E402
from fastapi.responses import JSONResponse  # noqa: E402
from starlette.exceptions import HTTPException as StarletteHTTPException  # noqa: E402

SERVICE_NAME = "crimsondesk-kronos"
SERVICE_VERSION = "1.0.0"
MODEL_ID = os.getenv("KRONOS_MODEL", "NeoQuasar/Kronos-mini").strip() or "NeoQuasar/Kronos-mini"
TOKENIZER_ID = os.getenv("KRONOS_TOKENIZER", "NeoQuasar/Kronos-Tokenizer-2k").strip() or "NeoQuasar/Kronos-Tokenizer-2k"


def _env_float(name: str, default: float) -> float:
    raw = os.getenv(name, "").strip()
    try:
        value = float(raw) if raw else default
    except ValueError:
        value = default
    return max(0.0, value)


def _env_int(name: str, default: int) -> int:
    raw = os.getenv(name, "").strip()
    try:
        return int(raw) if raw else default
    except ValueError:
        return default


MAX_CONTEXT = max(32, _env_int("KRONOS_MAX_CONTEXT", 512))
PATH_BUDGET_SECONDS = _env_float("KRONOS_PATH_BUDGET_SECONDS", 25.0)
MODEL_WAIT_SECONDS = _env_float("KRONOS_MODEL_WAIT_SECONDS", 20.0)

app = FastAPI(title="CrimsonDesk Kronos Forecast", version=SERVICE_VERSION)

_load_lock = threading.Lock()
_infer_lock = threading.Lock()
_model_event = threading.Event()
_state_lock = threading.Lock()
_state: Dict[str, Any] = {
    "predictor": None,
    "loading": False,
    "loaded": False,
    "error": None,
    "loaded_at": 0.0,
}


def _err(status: int, error: str, detail: Optional[str] = None, headers: Optional[Dict[str, str]] = None) -> JSONResponse:
    body: Dict[str, Any] = {"ok": False, "error": error}
    if detail:
        body["detail"] = detail
    return JSONResponse(status_code=status, content=body, headers=headers)


@app.exception_handler(StarletteHTTPException)
async def _http_exception_handler(_request: Request, exc: StarletteHTTPException) -> JSONResponse:
    code = {400: "invalid_request", 401: "unauthorized", 404: "not_found", 405: "method_not_allowed"}.get(exc.status_code, "http_error")
    detail = exc.detail if isinstance(exc.detail, str) else None
    headers = {"WWW-Authenticate": "Bearer"} if exc.status_code == 401 else None
    return _err(exc.status_code, code, detail, headers=headers)


@app.exception_handler(RequestValidationError)
async def _validation_exception_handler(_request: Request, exc: RequestValidationError) -> JSONResponse:
    return _err(400, "invalid_request", "request validation failed")


@app.exception_handler(Exception)
async def _unhandled_exception_handler(_request: Request, exc: Exception) -> JSONResponse:
    return _err(500, "inference_failed", f"{type(exc).__name__}: {exc}")


def _load_model_background() -> None:
    with _state_lock:
        if _state["loaded"] or _state["loading"]:
            return
        _state["loading"] = True
        _state["error"] = None
    try:
        # Heavy imports happen here so /health stays importable/instant.
        import torch  # noqa: F401
        from model import Kronos, KronosPredictor, KronosTokenizer

        tokenizer = KronosTokenizer.from_pretrained(TOKENIZER_ID)
        model = Kronos.from_pretrained(MODEL_ID)
        predictor = KronosPredictor(model, tokenizer, device="cpu", max_context=MAX_CONTEXT)
        with _state_lock:
            _state["predictor"] = predictor
            _state["loaded"] = True
            _state["loading"] = False
            _state["loaded_at"] = time.time()
            _state["error"] = None
        _model_event.set()
    except Exception as exc:  # pragma: no cover - depends on HF/torch
        with _state_lock:
            _state["loading"] = False
            _state["error"] = f"{type(exc).__name__}: {exc}"
        _model_event.set()


def _start_model_load() -> None:
    with _load_lock:
        with _state_lock:
            if _state["loaded"] or _state["loading"]:
                return
        t = threading.Thread(target=_load_model_background, name="kronos-model-loader", daemon=True)
        t.start()


@app.on_event("startup")
def _on_startup() -> None:
    _start_model_load()


def _check_auth(request: Request) -> None:
    expected = os.getenv("KRONOS_TOKEN", "").strip()
    if not expected:
        return
    supplied = ""
    auth = request.headers.get("authorization", "").strip()
    if auth.lower().startswith("bearer "):
        supplied = auth[7:].strip()
    if not supplied:
        supplied = request.headers.get("x-api-key", "").strip()
    if not supplied or not hmac.compare_digest(supplied.encode("utf-8"), expected.encode("utf-8")):
        raise StarletteHTTPException(status_code=401, detail="invalid or missing token")


def _require_predictor() -> Optional[Any]:
    with _state_lock:
        if _state["loaded"] and _state["predictor"] is not None:
            return _state["predictor"]
    _start_model_load()
    _model_event.wait(timeout=MODEL_WAIT_SECONDS)
    with _state_lock:
        if _state["loaded"] and _state["predictor"] is not None:
            return _state["predictor"]
        return None


def _json_response(content: Dict[str, Any], status_code: int = 200) -> JSONResponse:
    return JSONResponse(status_code=status_code, content=content)


def _predict_paths(req: Dict[str, Any], started: float) -> List[Dict[str, Any]]:
    """Run one or more Kronos paths; always returns at least the first path."""
    import numpy as np
    import pandas as pd

    predictor = _require_predictor()
    if predictor is None:
        with _state_lock:
            error = _state["error"]
        if error:
            raise RuntimeError(f"model_load_failed: {error}")
        raise TimeoutError("model_loading")

    bars: List[Dict[str, float]] = req["bars"]
    pred_len: int = req["pred_len"]
    interval_ms = infer_interval_ms(bars)
    last_t = int(bars[-1]["t"])
    y_ts_ms = future_timestamps(last_t, interval_ms, pred_len)

    df = pd.DataFrame(
        {
            "open": [b["o"] for b in bars],
            "high": [b["h"] for b in bars],
            "low": [b["l"] for b in bars],
            "close": [b["c"] for b in bars],
            "volume": [b["v"] for b in bars],
        }
    )
    # amount is derived from volume * mean(OHLC) inside KronosPredictor.predict
    x_timestamp = pd.Series(pd.to_datetime([int(b["t"]) for b in bars], unit="ms", utc=True))
    y_timestamp = pd.Series(pd.to_datetime(y_ts_ms, unit="ms", utc=True))

    wanted_paths = max(1, int(req["paths"]) if int(req["paths"]) > 0 else 1)
    sample_count = int(req["sample_count"])
    results: List[Dict[str, Any]] = []

    for i in range(wanted_paths):
        if i > 0 and (time.time() - started) > PATH_BUDGET_SECONDS:
            break
        # First path honors sample_count; extra paths are single-sample draws
        # that feed the p10/p90 band and keep cold CPU latency bounded.
        samples = sample_count if i == 0 else 1
        out = predictor.predict(
            df=df,
            x_timestamp=x_timestamp,
            y_timestamp=y_timestamp,
            pred_len=pred_len,
            T=float(req["T"]),
            top_k=0,
            top_p=float(req["top_p"]),
            sample_count=samples,
            verbose=False,
        )
        opens = [float(v) for v in out["open"].tolist()]
        highs = [float(v) for v in out["high"].tolist()]
        lows = [float(v) for v in out["low"].tolist()]
        closes = [float(v) for v in out["close"].tolist()]
        vols = [float(v) for v in out["volume"].tolist()] if "volume" in out.columns else [0.0] * pred_len
        for seq in (opens, highs, lows, closes, vols):
            for idx, v in enumerate(seq):
                if not math.isfinite(v):
                    seq[idx] = 0.0
        results.append(
            {
                "y_ts_ms": y_ts_ms,
                "opens": opens,
                "highs": highs,
                "lows": lows,
                "closes": closes,
                "vols": vols,
            }
        )
    if not results:
        raise RuntimeError("no forecast paths produced")
    return results


@app.get("/health")
def health() -> JSONResponse:
    with _state_lock:
        loaded = bool(_state["loaded"])
        loading = bool(_state["loading"])
        error = _state["error"]
        loaded_at = float(_state["loaded_at"])
    return _json_response(
        {
            "ok": True,
            "status": "ok",
            "service": SERVICE_NAME,
            "version": SERVICE_VERSION,
            "model": MODEL_ID,
            "tokenizer": TOKENIZER_ID,
            "device": "cpu",
            "max_context": MAX_CONTEXT,
            "model_loaded": loaded,
            "model_loading": loading,
            "load_error": error,
            "loaded_at": int(loaded_at * 1000) if loaded_at else 0,
            "time": int(time.time() * 1000),
        }
    )


@app.post("/forecast")
async def forecast(request: Request) -> JSONResponse:
    _check_auth(request)
    started = time.time()
    started_ms = int(started * 1000)
    try:
        raw = await request.json()
    except Exception:
        return _err(400, "invalid_request", "invalid JSON body")
    try:
        req = validate_forecast_request(raw)
    except ValidationError as exc:
        return _err(400, "invalid_request", str(exc))

    try:
        if _require_predictor() is None:
            with _state_lock:
                error = _state["error"]
            if error:
                return _err(500, "inference_failed", f"model_load_failed: {error}")
            return _err(503, "model_loading", f"model did not finish loading within {MODEL_WAIT_SECONDS:.0f}s")
        if not _infer_lock.acquire(timeout=5.0):
            return _err(503, "model_loading", "inference busy")
        try:
            paths = _predict_paths(req, started)
        finally:
            _infer_lock.release()
    except TimeoutError:
        return _err(503, "model_loading", f"model did not finish loading within {MODEL_WAIT_SECONDS:.0f}s")
    except Exception as exc:
        return _err(500, "inference_failed", f"{type(exc).__name__}: {exc}")

    try:
        pred_len = int(req["pred_len"])
        bars = req["bars"]
        last_close = float(bars[-1]["c"])
        y_ts_ms = paths[0]["y_ts_ms"]
        n_paths = len(paths)
        mean_opens: List[float] = []
        mean_highs: List[float] = []
        mean_lows: List[float] = []
        mean_closes: List[float] = []
        mean_vols: List[float] = []
        for i in range(pred_len):
            mean_opens.append(sum(p["opens"][i] for p in paths) / n_paths)
            mean_highs.append(sum(p["highs"][i] for p in paths) / n_paths)
            mean_lows.append(sum(p["lows"][i] for p in paths) / n_paths)
            mean_closes.append(sum(p["closes"][i] for p in paths) / n_paths)
            mean_vols.append(sum(p["vols"][i] for p in paths) / n_paths)

        # Keep candles internally coherent before returning.
        for i in range(pred_len):
            o = mean_opens[i]
            c = mean_closes[i]
            hi = max(mean_highs[i], o, c)
            lo = min(mean_lows[i], o, c)
            mean_highs[i] = hi
            mean_lows[i] = lo

        forecast_arr = [
            {
                "t": int(y_ts_ms[i]),
                "o": float(mean_opens[i]),
                "h": float(mean_highs[i]),
                "l": float(mean_lows[i]),
                "c": float(mean_closes[i]),
                "v": float(mean_vols[i]),
            }
            for i in range(pred_len)
        ]
        paths_closes = [p["closes"] for p in paths]
        band = fallback_band(last_close, bars, pred_len, paths_closes, y_ts_ms, mean_closes)
        expected_change_pct, bias = build_summary(last_close, mean_closes)
        confidence = compute_confidence(expected_change_pct, last_close, paths_closes, band)
        elapsed_ms = int((time.time() - started) * 1000)
        return _json_response(
            {
                "ok": True,
                "symbol": req["symbol"],
                "timeframe": req["timeframe"],
                "pred_len": pred_len,
                "forecast": forecast_arr,
                "band": band,
                "last_close": last_close,
                "expected_change_pct": float(expected_change_pct),
                "bias": bias,
                "confidence": confidence,
                "model": MODEL_ID,
                "paths_used": n_paths,
                "generated_at": started_ms,
                "elapsed_ms": elapsed_ms,
            }
        )
    except Exception as exc:
        return _err(500, "inference_failed", f"{type(exc).__name__}: {exc}")


if __name__ == "__main__":  # pragma: no cover
    import uvicorn

    port = int(os.getenv("PORT", "8000"))
    uvicorn.run("server:app", host="0.0.0.0", port=port, log_level="info")
