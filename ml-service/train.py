"""Train real-data, water-level-only models without crossing missing-date gaps."""
import json, time, os
import numpy as np
import pandas as pd
import joblib
import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
from sklearn.linear_model import LinearRegression
from sklearn.ensemble import RandomForestRegressor
from sklearn.pipeline import make_pipeline
from sklearn.preprocessing import StandardScaler
from sklearn.metrics import mean_absolute_error, mean_squared_error, r2_score
from xgboost import XGBRegressor
from lightgbm import LGBMRegressor
from features import build_features, HORIZON

os.makedirs("models", exist_ok=True)
os.makedirs("reports", exist_ok=True)
raw = pd.read_csv("data/reservoir_dataset.csv")
if not {"date", "water_level"}.issubset(raw.columns):
    raise ValueError("Training CSV must contain date,water_level.")
raw["date"] = pd.to_datetime(raw["date"], errors="coerce")
raw["water_level"] = pd.to_numeric(raw["water_level"], errors="coerce")
raw = raw.dropna(subset=["date", "water_level"]).sort_values("date").drop_duplicates("date").reset_index(drop=True)
if len(raw) < 200:
    raise ValueError("Need at least 200 real water-level observations for a useful training/evaluation run.")

# Build samples only inside uninterrupted daily segments; never pretend a row gap is one day.
groups = raw["date"].diff().dt.days.ne(1).cumsum()
parts = []
for _, seg in raw.groupby(groups):
    if len(seg) < 45:
        continue
    seg = seg.reset_index(drop=True)
    feat = build_features(seg, [])
    target = seg["water_level"].shift(-HORIZON)
    sample = feat.copy()
    sample["target_level"] = target
    sample["current_level"] = seg["water_level"]
    sample["date"] = seg["date"]
    sample = sample.dropna().reset_index(drop=True)
    if not sample.empty:
        parts.append(sample)
if not parts:
    raise ValueError("No uninterrupted daily segment is long enough. Obtain a longer continuous water-level series.")
data = pd.concat(parts, ignore_index=True).sort_values("date").reset_index(drop=True)
feature_names = [c for c in data.columns if c not in ("target_level", "current_level", "date")]
split = int(len(data) * .8)
if split < 100 or len(data)-split < 20:
    raise ValueError(f"Not enough usable samples after date-gap handling: {len(data)}")
Xtr, Xte = data.loc[:split-1, feature_names], data.loc[split:, feature_names]
ytr = data.loc[:split-1, "target_level"].values - data.loc[:split-1, "current_level"].values
actual = data.loc[split:, "target_level"].values
current = data.loc[split:, "current_level"].values

models = {
 "Linear Regression": make_pipeline(StandardScaler(), LinearRegression()),
 "Random Forest": RandomForestRegressor(n_estimators=250, min_samples_leaf=2, random_state=42, n_jobs=-1),
 "XGBoost": XGBRegressor(n_estimators=350, max_depth=3, learning_rate=.04, subsample=.9,
                          colsample_bytree=.9, objective="reg:squarederror", random_state=42, n_jobs=1),
 "LightGBM": LGBMRegressor(n_estimators=300, num_leaves=15, learning_rate=.04, random_state=42, n_jobs=1, verbose=-1)
}
def calc(y, p):
    return {"MAE": float(mean_absolute_error(y,p)),
            "RMSE": float(np.sqrt(mean_squared_error(y,p))),
            "R2": float(r2_score(y,p)),
            "MAPE": float(np.mean(np.abs((y[np.abs(y)>1e-6]-p[np.abs(y)>1e-6])/y[np.abs(y)>1e-6]))*100)}
results, predictions = {}, {}
# Persistence baseline for context
results["Naive baseline (persistence)"] = calc(actual, current)
results["Naive baseline (persistence)"]["train_seconds"] = 0.0
for name, model in models.items():
    t = time.time()
    model.fit(Xtr, ytr)
    pred = model.predict(Xte) + current
    predictions[name] = pred
    results[name] = calc(actual, pred)
    results[name]["train_seconds"] = round(time.time()-t, 2)
    results[name]["alert_accuracy"] = None
    joblib.dump(model, f"models/{name.lower().replace(' ', '_')}.joblib")
    print(name, results[name])
best = min(models, key=lambda k: results[k]["RMSE"])
json.dump({"horizon_days": HORIZON, "best_model": best, "train_rows": int(len(Xtr)),
           "test_rows": int(len(Xte)), "n_features": len(feature_names),
           "results": results, "data_type": "real water-level observations; date gaps excluded",
           "alert_thresholds_configured": False},
          open("models/metrics.json","w"), indent=2)
json.dump({"features": feature_names, "columns": [], "horizon": HORIZON,
           "target": "water_level", "data_type": "water-level-only real dataset"},
          open("models/meta.json","w"), indent=2)
out = pd.DataFrame({"date": data.loc[split:, "date"].dt.strftime("%Y-%m-%d").values,
                    "actual": actual, "current_level": current})
for name, pred in predictions.items(): out[name] = np.round(pred,3)
out.to_csv("models/test_predictions.csv", index=False)
plt.figure(figsize=(11,4))
plt.plot(pd.to_datetime(out["date"]), out["actual"], label="Actual", color="black")
for name in predictions: plt.plot(pd.to_datetime(out["date"]), out[name], label=name, linewidth=1)
plt.legend(); plt.ylabel("Water level (m)"); plt.title("7-day ahead forecast: real-data holdout test")
plt.tight_layout(); plt.savefig("reports/actual_vs_predicted.png", dpi=130); plt.close()
print("Best by RMSE:", best, "| train:", len(Xtr), "| test:", len(Xte))
