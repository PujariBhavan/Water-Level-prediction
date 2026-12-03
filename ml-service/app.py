"""Flask ML service for 7-day water-level forecasts."""
import json, os, joblib
import pandas as pd
from flask import Flask, request, jsonify
from features import build_features, alert_for, HORIZON

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
app = Flask(__name__)

def load_json(name):
    with open(os.path.join(BASE_DIR, "models", name), encoding="utf-8") as f:
        return json.load(f)

META = load_json("meta.json")
METRICS = load_json("metrics.json")
MODELS = {n: joblib.load(os.path.join(BASE_DIR, "models", f"{n.lower().replace(' ', '_')}.joblib"))
          for n in ("Linear Regression", "Random Forest", "XGBoost", "LightGBM")}

@app.get("/health")
def health():
    return {"status": "UP", "models": list(MODELS), "training_data": META.get("data_type", "unknown")}

@app.get("/metrics")
def metrics():
    return jsonify(METRICS)

@app.get("/backtest")
def backtest():
    df = pd.read_csv(os.path.join(BASE_DIR, "models", "test_predictions.csv"))
    return jsonify(df.to_dict(orient="list"))

@app.post("/predict")
def predict():
    body = request.get_json(force=True)
    hist = pd.DataFrame(body.get("history", []))
    if not {"date", "water_level"}.issubset(hist.columns) or len(hist) < 31:
        return jsonify({"error": "Need at least 31 historical observations with date and water_level."}), 400
    hist["date"] = pd.to_datetime(hist["date"], errors="coerce")
    hist["water_level"] = pd.to_numeric(hist["water_level"], errors="coerce")
    hist = hist.dropna(subset=["date", "water_level"]).sort_values("date").drop_duplicates("date").set_index("date")
    if len(hist) < 31:
        return jsonify({"error": "Not enough valid date/water_level observations."}), 400
    base_date = hist.index.max()
    # Reindex to calendar days. Interpolate only short gaps (up to 5 days); never fabricate a long gap.
    daily_index = pd.date_range(hist.index.min(), base_date, freq="D")
    daily = hist.reindex(daily_index)
    missing = daily["water_level"].isna()
    if missing.any():
        # A recent long gap makes the feature window unreliable. Only fill small internal gaps.
        groups = (missing != missing.shift(fill_value=False)).cumsum()
        runs = [int(g.sum()) for _, g in daily.loc[missing].groupby(groups[missing])]
        if runs and max(runs) > 5:
            return jsonify({"error": "History contains a gap longer than 5 days. Select a base date inside a continuous daily segment or upload valid daily observations. Missing water levels were not invented."}), 400
        daily["water_level"] = daily["water_level"].interpolate(limit=5, limit_area="inside")
    # Use the last 45 calendar days and ensure the actual selected base date is the final date.
    daily = daily.tail(45).reset_index(names="date")
    if len(daily) < 31 or daily["water_level"].isna().any():
        return jsonify({"error": "Need at least 31 consecutive usable daily observations before the selected date."}), 400
    feature_df = build_features(daily, [])
    feature_names = META["features"]
    X = feature_df.reindex(columns=feature_names).iloc[[-1]]
    if X.isna().any().any():
        return jsonify({"error": "Not enough consecutive history to calculate forecasting features. Choose a later date in a continuous segment."}), 400
    current = float(daily["water_level"].iloc[-1])
    last = pd.Timestamp(daily["date"].iloc[-1])
    wanted = body.get("model", "all")
    out = []
    for name, model in MODELS.items():
        if wanted not in ("all", name):
            continue
        level = current + float(model.predict(X)[0])
        out.append({"model": name, "predicted_level": round(level, 3),
                    "alert": alert_for(level)})
    return jsonify({"current_level": current, "current_date": last.strftime("%Y-%m-%d"),
                    "target_date": (last + pd.Timedelta(days=HORIZON)).strftime("%Y-%m-%d"),
                    "horizon_days": HORIZON, "best_model": METRICS["best_model"], "predictions": out})

if __name__ == "__main__":
    app.run(host="127.0.0.1", port=int(os.environ.get("PORT", "5001")))
