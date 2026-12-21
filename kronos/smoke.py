"""Dependency-light smoke test for the Kronos protocol helpers.

Runs without torch/pandas/fastapi: exercises request validation, timestamp
inference, band construction and bias/confidence math. Exit code 0 on pass.
"""
from __future__ import annotations

import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from core import (  # noqa: E402
    ValidationError,
    build_summary,
    compute_confidence,
    determine_bias,
    fallback_band,
    future_timestamps,
    infer_interval_ms,
    validate_forecast_request,
)


def make_bars(n: int = 40, start_ms: int = 1_700_000_000_000, step_ms: int = 900_000):
    bars = []
    for i in range(n):
        c = 1.1000 + i * 0.0001
        bars.append({
            "t": start_ms + i * step_ms,
            "o": c - 0.0002,
            "h": c + 0.0003,
            "l": c - 0.0004,
            "c": c,
            "v": 100.0 + i,
        })
    return bars


def expect_error(body, fragment: str):
    try:
        validate_forecast_request(body)
    except ValidationError as exc:
        assert fragment in str(exc), f"expected {fragment!r} in {str(exc)!r}"
        return
    raise AssertionError(f"expected ValidationError containing {fragment!r}")


def main() -> int:
    base = {"symbol": "EURUSD", "timeframe": "M15", "bars": make_bars(40)}
    req = validate_forecast_request(base)
    assert req["pred_len"] == 24
    assert req["sample_count"] == 3
    assert req["paths"] == 3
    assert req["T"] == 1.0
    assert req["top_p"] == 0.9

    # min bars and lookback capping
    expect_error({"symbol": "EURUSD", "timeframe": "M15", "bars": make_bars(31)}, "at least 32")
    os.environ["KRONOS_MIN_BARS"] = "16"
    assert len(validate_forecast_request({"symbol": "EURUSD", "timeframe": "M15", "bars": make_bars(16)})["bars"]) == 16
    os.environ.pop("KRONOS_MIN_BARS", None)
    capped = validate_forecast_request({"symbol": "EURUSD", "timeframe": "M15", "bars": make_bars(600)})["bars"]
    assert len(capped) == 512

    # numeric and timestamp validation
    bad = make_bars(40)
    bad[5]["c"] = float("nan")
    expect_error({"symbol": "EURUSD", "timeframe": "M15", "bars": bad}, "finite")
    bad = make_bars(40)
    bad[5]["c"] = 0.0
    expect_error({"symbol": "EURUSD", "timeframe": "M15", "bars": bad}, "> 0")
    bad = make_bars(40)
    bad[5]["l"] = -1.0
    expect_error({"symbol": "EURUSD", "timeframe": "M15", "bars": bad}, "> 0")
    bad = make_bars(40)
    bad[6]["t"] = bad[5]["t"]
    expect_error({"symbol": "EURUSD", "timeframe": "M15", "bars": bad}, "strictly increasing")
    bad = make_bars(40)
    del bad[3]["v"]
    expect_error({"symbol": "EURUSD", "timeframe": "M15", "bars": bad}, "missing_field")

    # parameter bounds
    expect_error({**base, "pred_len": 0}, "pred_len")
    expect_error({**base, "pred_len": 121}, "pred_len")
    expect_error({**base, "sample_count": 9}, "sample_count")
    expect_error({**base, "paths": 6}, "paths")
    expect_error({**base, "T": 2.5}, "T")
    expect_error({**base, "top_p": 0.05}, "top_p")

    assert infer_interval_ms(make_bars(2, step_ms=300_000)) == 300_000
    assert infer_interval_ms(make_bars(1)) == 900_000
    ts = future_timestamps(1_700_000_000_000, 900_000, 3)
    assert ts == [1_700_000_900_000, 1_700_001_800_000, 1_700_002_700_000]

    assert determine_bias(0.2) == "bullish"
    assert determine_bias(-0.2) == "bearish"
    assert determine_bias(0.01) == "neutral"
    chg, bias = build_summary(100.0, [99.0, 101.0])
    assert abs(chg - 1.0) < 1e-9 and bias == "bullish"

    bars = make_bars(40)
    last_close = bars[-1]["c"]
    mean_closes = [last_close + 0.0002 * (i + 1) for i in range(6)]
    paths_closes = [
        [c - 0.0001 for c in mean_closes],
        mean_closes,
        [c + 0.0001 for c in mean_closes],
    ]
    band = fallback_band(last_close, bars, 6, paths_closes, ts[:3] + [0, 0, 0], mean_closes)
    assert len(band) == 6 and all(b["hi"] >= b["lo"] for b in band)
    conf = compute_confidence(0.5, last_close, paths_closes, band)
    assert 0.0 <= conf <= 1.0
    single = fallback_band(last_close, bars, 6, [mean_closes], ts[:3] + [0, 0, 0], mean_closes)
    assert len(single) == 6 and all(b["hi"] >= b["lo"] for b in single)

    print("kronos smoke: OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
