"""Shared feature engineering for 7-calendar-day water-level forecasts."""
import numpy as np
import pandas as pd

HORIZON = 7
BASE_COLS = ["rainfall", "inflow", "outflow", "temperature", "evaporation"]
MIN_HISTORY = 30
# Alert thresholds are intentionally disabled until verified official Srisailam operating thresholds are configured.
FLOOD_LEVEL = None
SCARCITY_LEVEL = None

def build_features(df, cols=()):
    df = df.sort_values("date").reset_index(drop=True)
    f = pd.DataFrame(index=df.index)
    lv = pd.to_numeric(df["water_level"], errors="coerce")
    f["level"] = lv
    for l in (1, 2, 3, 7, 14, 30):
        f[f"level_lag{l}"] = lv.shift(l)
    f["level_diff1"] = lv.diff(1)
    f["level_diff7"] = lv.diff(7)
    for c in cols:
        values = pd.to_numeric(df[c], errors="coerce")
        f[c] = values
        f[f"{c}_lag1"] = values.shift(1)
        for w in (3, 7, 14, 30):
            f[f"{c}_mean{w}"] = values.rolling(w, min_periods=w).mean()
    if "rainfall" in cols:
        f["rain_sum7"] = pd.to_numeric(df["rainfall"], errors="coerce").rolling(7, min_periods=7).sum()
        f["rain_sum30"] = pd.to_numeric(df["rainfall"], errors="coerce").rolling(30, min_periods=30).sum()
    if "inflow" in cols and "outflow" in cols:
        f["net_flow3"] = (pd.to_numeric(df["inflow"], errors="coerce") - pd.to_numeric(df["outflow"], errors="coerce")).rolling(3, min_periods=3).mean()
        f["net_flow7"] = (pd.to_numeric(df["inflow"], errors="coerce") - pd.to_numeric(df["outflow"], errors="coerce")).rolling(7, min_periods=7).mean()
    d = pd.to_datetime(df["date"])
    f["doy_sin"] = np.sin(2 * np.pi * d.dt.dayofyear / 365.25)
    f["doy_cos"] = np.cos(2 * np.pi * d.dt.dayofyear / 365.25)
    f["month"] = d.dt.month
    return f

def alert_for(level):
    if FLOOD_LEVEL is None or SCARCITY_LEVEL is None:
        return "THRESHOLD NOT CONFIGURED"
    if level >= FLOOD_LEVEL:
        return "FLOOD RISK"
    if level <= SCARCITY_LEVEL:
        return "WATER SCARCITY"
    return "NORMAL"
