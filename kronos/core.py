"""Pure validation, banding and summary helpers for the Kronos forecast API.

Kept free of torch/pandas/fastapi imports so `smoke.py` can exercise the
protocol logic on machines without the heavy ML stack installed.
"""
from __future__ import annotations

import math
import os
from typing import Any, Dict, List, Optional, Tuple

DEFAULT_PRED_LEN = 24
DEFAULT_SAMPLE_COUNT = 3
DEFAULT_PATHS = 3
FALLBACK_INTERVAL_MS = 15 * 60 * 1000  # 15m
MAX_LOOKBACK = 512
NEUTRAL_THRESHOLD_PCT = 0.05


class ValidationError(ValueError):
    pass


def min_bars() -> int:
    raw = os.getenv("KRONOS_MIN_BARS", "32").strip()
    try:
        value = int(raw)
    except ValueError:
        value = 32
    # Never accept fewer than 16 bars, even when overridden.
    return max(16, value)


def _number(value: Any, name: str, idx: int) -> float:
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise ValidationError(f"bars[{idx}].{name} must be a number")
    f = float(value)
    if not math.isfinite(f):
        raise ValidationError(f"bars[{idx}].{name} must be finite")
    return f


def _int(value: Any, name: str) -> int:
    if isinstance(value, bool) or not isinstance(value, int):
        raise ValidationError(f"{name} must be an integer")
    return int(value)


def _opt_number(body: Dict[str, Any], name: str, default: float, lo: float, hi: float) -> float:
    if name not in body or body[name] is None:
        return default
    value = body[name]
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise ValidationError(f"{name} must be a number")
    f = float(value)
    if not math.isfinite(f) or f < lo or f > hi:
        raise ValidationError(f"{name} must be between {lo} and {hi}")
    return f


def _opt_int(body: Dict[str, Any], name: str, default: int, lo: int, hi: int) -> int:
    if name not in body or body[name] is None:
        return default
    value = body[name]
    if isinstance(value, bool) or not isinstance(value, int):
        raise ValidationError(f"{name} must be an integer")
    if value < lo or value > hi:
        raise ValidationError(f"{name} must be between {lo} and {hi}")
    return int(value)


def validate_forecast_request(body: Any) -> Dict[str, Any]:
    """Validate the /forecast JSON body and return a normalized request.

    Raises ValidationError with a human-readable message on bad input.
    """
    if not isinstance(body, dict):
        raise ValidationError("request body must be a JSON object")

    symbol = body.get("symbol")
    if not isinstance(symbol, str) or not symbol.strip():
        raise ValidationError("missing_field: symbol")
    symbol = symbol.strip()[:32]

    timeframe = body.get("timeframe", "M15")
    if not isinstance(timeframe, str) or not timeframe.strip():
        raise ValidationError("invalid_field: timeframe")
    timeframe = timeframe.strip().upper()[:8]

    bars_raw = body.get("bars")
    if not isinstance(bars_raw, list):
        raise ValidationError("missing_field: bars")
    required_bars = min_bars()
    if len(bars_raw) < required_bars:
        raise ValidationError(f"bars must contain at least {required_bars} entries")
    if len(bars_raw) > 5000:
        raise ValidationError("bars exceeds maximum of 5000 entries")

    bars: List[Dict[str, float]] = []
    prev_t: Optional[int] = None
    for idx, item in enumerate(bars_raw):
        if not isinstance(item, dict):
            raise ValidationError(f"bars[{idx}] must be an object")
        for key in ("t", "o", "h", "l", "c", "v"):
            if key not in item or item[key] is None:
                raise ValidationError(f"missing_field: bars[{idx}].{key}")
        t_val = item["t"]
        if isinstance(t_val, bool) or not isinstance(t_val, (int, float)):
            raise ValidationError(f"bars[{idx}].t must be numeric epoch ms")
        if isinstance(t_val, float) and not t_val.is_integer():
            raise ValidationError(f"bars[{idx}].t must be integer epoch ms")
        t = int(t_val)
        if t <= 0:
            raise ValidationError(f"bars[{idx}].t must be positive epoch ms")
        if prev_t is not None and t <= prev_t:
            raise ValidationError(f"bars timestamps must be strictly increasing (index {idx})")
        prev_t = t

        o = _number(item["o"], "o", idx)
        h = _number(item["h"], "h", idx)
        l = _number(item["l"], "l", idx)
        c = _number(item["c"], "c", idx)
        v = _number(item["v"], "v", idx)
        for name, val in (("o", o), ("h", h), ("l", l), ("c", c)):
            if val <= 0.0:
                raise ValidationError(f"bars[{idx}].{name} must be > 0")
        if v < 0.0:
            raise ValidationError(f"bars[{idx}].v must be >= 0")
        bars.append({"t": float(t), "o": o, "h": h, "l": l, "c": c, "v": v})

    pred_len = _opt_int(body, "pred_len", DEFAULT_PRED_LEN, 1, 120)
    sample_count = _opt_int(body, "sample_count", DEFAULT_SAMPLE_COUNT, 1, 8)
    paths = _opt_int(body, "paths", DEFAULT_PATHS, 0, 5)
    T = _opt_number(body, "T", 1.0, 0.1, 2.0)
    top_p = _opt_number(body, "top_p", 0.9, 0.1, 1.0)

    # Cap lookback at MAX_LOOKBACK most recent bars.
    if len(bars) > MAX_LOOKBACK:
        bars = bars[-MAX_LOOKBACK:]

    return {
        "symbol": symbol,
        "timeframe": timeframe,
        "bars": bars,
        "pred_len": pred_len,
        "sample_count": sample_count,
        "paths": paths,
        "T": T,
        "top_p": top_p,
    }


def infer_interval_ms(bars: List[Dict[str, float]]) -> int:
    if len(bars) >= 2:
        delta = int(round(bars[-1]["t"] - bars[-2]["t"]))
        if delta > 0:
            return delta
    return FALLBACK_INTERVAL_MS


def future_timestamps(last_t: int, interval_ms: int, pred_len: int) -> List[int]:
    return [int(last_t + interval_ms * (i + 1)) for i in range(pred_len)]


def determine_bias(expected_change_pct: float) -> str:
    if expected_change_pct > NEUTRAL_THRESHOLD_PCT:
        return "bullish"
    if expected_change_pct < -NEUTRAL_THRESHOLD_PCT:
        return "bearish"
    return "neutral"


def fallback_band(
    last_close: float,
    bars: List[Dict[str, float]],
    pred_len: int,
    paths_closes: List[List[float]],
    timestamps: List[int],
    pred_closes: List[float],
) -> List[Dict[str, float]]:
    """Compute p10/p90 close band.

    With >=2 completed paths, uses the empirical 10th/90th percentile per
    horizon. With a single path, widens a normal 80% interval from recent
    high-low range (or 0.1% of price) scaled by sqrt(horizon).
    """
    band: List[Dict[str, float]] = []
    n_paths = len(paths_closes)
    if n_paths >= 2:
        for step in range(pred_len):
            vals = sorted(p[step] for p in paths_closes if step < len(p))
            if not vals:
                vals = [pred_closes[step]]
            lo = _percentile(vals, 10.0)
            hi = _percentile(vals, 90.0)
            if hi < lo:
                lo, hi = hi, lo
            band.append({"t": timestamps[step], "lo": float(lo), "hi": float(hi)})
        return band

    ranges = [b["h"] - b["l"] for b in bars[-20:] if b["h"] >= b["l"]]
    avg_range = sum(ranges) / len(ranges) if ranges else last_close * 0.001
    sigma = max(avg_range * 0.5, last_close * 0.0005)
    for step in range(pred_len):
        width = 1.2816 * sigma * math.sqrt(step + 1)
        center = pred_closes[step]
        band.append({
            "t": timestamps[step],
            "lo": float(center - width),
            "hi": float(center + width),
        })
    return band


def _percentile(sorted_vals: List[float], q: float) -> float:
    if not sorted_vals:
        return 0.0
    if len(sorted_vals) == 1:
        return float(sorted_vals[0])
    pos = (len(sorted_vals) - 1) * (q / 100.0)
    lo = int(math.floor(pos))
    hi = int(math.ceil(pos))
    if lo == hi:
        return float(sorted_vals[lo])
    frac = pos - lo
    return float(sorted_vals[lo] * (1.0 - frac) + sorted_vals[hi] * frac)


def compute_confidence(
    expected_change_pct: float,
    last_close: float,
    paths_closes: List[List[float]],
    band: List[Dict[str, float]],
) -> float:
    """Heuristic 0..1 confidence from path agreement, move size and band width."""
    if last_close <= 0:
        return 0.0
    final_dir = 1 if expected_change_pct > 0 else (-1 if expected_change_pct < 0 else 0)
    if paths_closes and len(paths_closes) >= 2:
        agreeing = 0
        counted = 0
        for path in paths_closes:
            if not path:
                continue
            change = path[-1] - last_close
            counted += 1
            if final_dir == 0:
                if abs(change / last_close * 100.0) <= NEUTRAL_THRESHOLD_PCT:
                    agreeing += 1
            elif change * final_dir > 0:
                agreeing += 1
        agreement = agreeing / counted if counted else 0.0
    else:
        agreement = 0.55 if final_dir != 0 else 0.5

    move_score = min(1.0, abs(expected_change_pct) / 0.5)
    if band:
        final_lo = band[-1]["lo"]
        final_hi = band[-1]["hi"]
        band_pct = max(0.0, (final_hi - final_lo) / last_close * 100.0)
        tightness = max(0.0, min(1.0, 1.0 - band_pct / 2.0))
    else:
        tightness = 0.4

    score = 0.15 + 0.45 * agreement + 0.20 * move_score + 0.20 * tightness
    return float(max(0.05, min(0.95, score)))


def build_summary(
    last_close: float,
    pred_closes: List[float],
) -> Tuple[float, str]:
    if not pred_closes or last_close <= 0:
        return 0.0, "neutral"
    change_pct = (float(pred_closes[-1]) - last_close) / last_close * 100.0
    return change_pct, determine_bias(change_pct)
