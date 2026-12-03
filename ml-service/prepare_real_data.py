"""
OPTIONAL: build a REAL dataset by merging
  (1) reservoir level CSV downloaded from NWDP/CWC  (date + level [+ storage])   -- you download manually
  (2) daily weather from NASA POWER (rainfall, temperature, evaporation)          -- fetched by this script
on the DATE column (inner join).  Output: data/reservoir_dataset.csv  (same format train.py expects).

Usage:
  python prepare_real_data.py --level-csv nsp_levels.csv --date-col "Date" --level-col "Water Level (m)" \
                              --lat 16.57 --lon 79.31
NOTE: written against the NASA POWER public API format; I could not test it here (no internet in my sandbox),
and the exact column names in the NWDP files differ per reservoir, hence --date-col / --level-col.
CWC level files normally have NO inflow/outflow, so those columns are left out; train.py/app.py automatically
use only the columns that exist.  If you have storage (MCM) you can derive net inflow = storage(t)-storage(t-1) (+outflow).
"""
import argparse, requests, pandas as pd

ap = argparse.ArgumentParser()
ap.add_argument("--level-csv", required=True); ap.add_argument("--date-col", required=True)
ap.add_argument("--level-col", required=True); ap.add_argument("--lat", type=float, required=True)
ap.add_argument("--lon", type=float, required=True); ap.add_argument("--dayfirst", action="store_true", default=True)
a = ap.parse_args()

lv = pd.read_csv(a.level_csv)
lv = lv.rename(columns={a.date_col: "date", a.level_col: "water_level"})[["date", "water_level"]]
lv["date"] = pd.to_datetime(lv["date"], dayfirst=a.dayfirst, errors="coerce")
lv["water_level"] = pd.to_numeric(lv["water_level"], errors="coerce")
lv = lv.dropna().drop_duplicates("date").sort_values("date")
start, end = lv["date"].min().strftime("%Y%m%d"), lv["date"].max().strftime("%Y%m%d")

url = ("https://power.larc.nasa.gov/api/temporal/daily/point?parameters=PRECTOTCORR,T2M,EVLAND"
       f"&community=AG&longitude={a.lon}&latitude={a.lat}&start={start}&end={end}&format=JSON")
js = requests.get(url, timeout=120).json()["properties"]["parameter"]
w = pd.DataFrame(js); w.index = pd.to_datetime(w.index, format="%Y%m%d"); w = w.replace(-999, float("nan"))
w = w.rename(columns={"PRECTOTCORR": "rainfall", "T2M": "temperature", "EVLAND": "evaporation"}).reset_index(names="date")

df = lv.merge(w, on="date", how="inner")                       # merge on date
full = pd.DataFrame({"date": pd.date_range(df["date"].min(), df["date"].max())}).merge(df, on="date", how="left")
full = full.interpolate(limit=5).dropna()                      # fill short gaps only
full["date"] = full["date"].dt.strftime("%Y-%m-%d")
full.round(3).to_csv("data/reservoir_dataset.csv", index=False)
print(full.describe().T[["count", "min", "mean", "max"]]); print("Now run: python train.py")
