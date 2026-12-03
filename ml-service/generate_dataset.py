"""
Generates a physically-based DAILY reservoir dataset (2012-2023) using a water-balance model.

WHY: the CWC / AP portals only give reservoir LEVEL (and storage). They do not give
inflow, outflow, rainfall, temperature and evaporation together, which the problem statement needs.
Here the level is NOT random: it is the result of
    S(t+1) = S(t) + inflow - outflow - evaporation_loss + rain_on_lake
and level = f(storage) (elevation-capacity curve).  So the relationships the ML must learn
(rain -> inflow with lag -> level rise, outflow -> level fall, evaporation -> small loss) are real physics.

Reservoir parameters are inspired by a large Krishna-basin reservoir (Nagarjuna Sagar scale).
Replace this file's output with real data using prepare_real_data.py when you have it.
"""
import numpy as np, pandas as pd

rng = np.random.default_rng(42)
dates = pd.date_range("2012-01-01", "2023-12-31", freq="D")
n = len(dates)
doy = dates.dayofyear.values

# ---- reservoir constants -------------------------------------------------
MDDL, FRL = 155.45, 179.83          # metres (dead level / full reservoir level)
S_MAX = 11000.0                      # MCM gross storage at FRL
AREA_MAX = 285.0                     # km2 water spread at FRL

# ---- climate -------------------------------------------------------------
year_strength = {y: rng.uniform(0.55, 1.5) for y in range(2012, 2024)}   # drought / good / flood years
strength = np.array([year_strength[d.year] for d in dates])

# monsoon wet-day probability (peak ~ early Aug), Markov wet/dry spells
p_wet = 0.06 + 0.62 * np.exp(-((doy - 215) / 38.0) ** 2)
rain = np.zeros(n); wet = False
for t in range(n):
    p = min(0.95, p_wet[t] * (1.35 if wet else 0.8))
    wet = rng.random() < p
    if wet:
        mean_mm = 4 + 20 * np.exp(-((doy[t] - 220) / 45.0) ** 2)
        rain[t] = rng.gamma(0.9, mean_mm * strength[t] / 0.9)
rain = np.round(np.clip(rain, 0, 220), 1)

temp = 28.5 + 5.5 * np.sin(2 * np.pi * (doy - 105) / 365) - 0.035 * rain + rng.normal(0, 0.9, n)
temp = np.round(temp, 1)
evap = np.clip(1.6 + 0.19 * (temp - 20) + 0.8 * np.sin(2 * np.pi * (doy - 90) / 365)
               - 0.012 * rain + rng.normal(0, 0.35, n), 0.8, 12)
evap = np.round(evap, 2)

# ---- upstream catchment: rain -> soil wetness -> routed inflow (MCM/day) --
soil = np.zeros(n); q = np.zeros(n)
for t in range(1, n):
    soil[t] = 0.93 * soil[t - 1] + rain[t]
    runoff = max(soil[t] - 35, 0) * 0.55
    q[t] = 0.90 * q[t - 1] + 0.10 * runoff * 1.3     # slow routing => inflow lags rainfall by days
inflow = np.round(np.clip(3 + q * (0.9 + 0.2 * rng.random(n)), 2, None), 2)

# ---- water balance loop --------------------------------------------------
S = np.zeros(n); level = np.zeros(n); outflow = np.zeros(n)
S[0] = 0.30 * S_MAX
def lvl(s): return MDDL + (FRL - MDDL) * (np.clip(s, 0, S_MAX) / S_MAX) ** 0.5

for t in range(n):
    frac = S[t] / S_MAX
    m = dates[t].month
    # irrigation demand (MCM/day): kharif Jul-Nov & rabi Dec-Mar, light in Apr-Jun (drinking water)
    if   m in (7, 8, 9, 10, 11): demand = 24 + 8 * rng.random()
    elif m in (12, 1, 2, 3):     demand = 17 + 6 * rng.random()
    else:                        demand = 6 + 3 * rng.random()
    # operating rule: curtail when low, extra release when nearly full (flood cushion)
    if   frac < 0.12: out = 0.35 * demand
    elif frac < 0.25: out = 0.70 * demand
    else:             out = demand
    if frac > 0.93:   out += (frac - 0.93) * 900          # spillway / flood release
    out = min(out, 0.9 * S[t])
    outflow[t] = out
    area = AREA_MAX * max(frac, 0.02) ** 0.7
    loss = evap[t] * area / 1000.0
    gain = rain[t] * area / 1000.0
    s_next = S[t] + inflow[t] - out - loss + gain
    if t + 1 < n: S[t + 1] = np.clip(s_next, 0.02 * S_MAX, S_MAX)
    level[t] = lvl(S[t])

level = np.round(level + rng.normal(0, 0.02, n), 2)       # manual gauge reading noise
df = pd.DataFrame({"date": dates.strftime("%Y-%m-%d"), "water_level": level, "rainfall": rain,
                   "inflow": inflow, "outflow": np.round(outflow, 2),
                   "temperature": temp, "evaporation": evap})
df.to_csv("data/reservoir_dataset.csv", index=False)
print(df.describe().round(2).T[["min", "mean", "max"]])
print("rows:", len(df))
