# Water Level Prediction — real data and Mac setup

## Updated fix for the Predict tab

This version is prepared for the Srisailam water-level-only CSV bundled as `srisailam_water_level_upload.csv`.
Use that file for import. The separate rainfall+water-level merged file has only 917 matching dates and is too sparse for daily forecasting.

- The prediction service now uses a model trained on the available real water-level records only; optional weather columns are not silently fabricated.
- Training and test windows are built only inside uninterrupted daily segments. Large gaps are not filled with made-up water levels.
- The Predict page offers only dates with at least 31 consecutive daily observations. A forecast is seven calendar days after the selected base date.
- The source includes a zero water-level row on 2022-05-31; this is treated as invalid and skipped by import/training.
- Srisailam-specific flood/scarcity thresholds are deliberately disabled until they can be verified from official reservoir operating data. The app will show `THRESHOLD NOT CONFIGURED`, not a misleading generic warning.
- The model metrics in this ZIP were recalculated using a chronological holdout from the provided historical water-level data. They are historical test metrics, not a guarantee of future accuracy.

## Important truth about the ZIP you received

The bundled `ml-service/data/reservoir_dataset.csv` is **synthetic demo data**, created by `generate_dataset.py`; it is not measured data from a named reservoir. It covers 2012-01-01 through 2023-12-31, so it cannot represent today's conditions in October 2026. Pre-trained model files and metrics in this ZIP were trained/evaluated on that synthetic dataset. Do not report those metrics as real-world model performance.

The app now does **not** silently load that demo CSV into MySQL. Import a validated real CSV on the Upload Data page. Synthetic data can be opted into with `LOAD_DEMO_DATA=true`, but only for a demonstration.

## Official real data sources

1. **Reservoir water level — Andhra Pradesh Surface Water Department, NWDP**: https://nwdp.nwic.gov.in/en/dataset/reservoir-water-level-manual-daily-andhra-pradesh-surface-water-department
   The portal lists daily manual reservoir-water-level CSV resources, including a 1970–2025 resource and a 2026–2030 resource. Download the resource, inspect its `Station` and `Data Acquisition Time` columns, and choose ONE station/reservoir. Filter to that same station before training. The portal's data is the source of measured water-level observations; verify the station name and units in the downloaded file.
2. **Alternative reservoir data — Central Water Commission, NWDP**: https://nwdp.nwic.gov.in/en/dataset/reservoir-water-level-manual-daily-centre-water-commission_cwc
3. **Daily weather variables — NASA POWER Daily API**: https://power.larc.nasa.gov/docs/services/api/temporal/daily/ . It provides gridded daily meteorological data. Join rainfall/temperature/evaporation to the selected station by calendar date and use its coordinates. Weather is a grid estimate, not a gauge at the dam.
4. Your earlier Andhra Pradesh rainfall dataset: https://nwdp.nwic.gov.in/en/dataset/rainfall-andhra-pradesh-surface-water-manual-daily/resource/b3b73a8c-31e1-4017-9de3-f94e91e17200 (if this exact resource fails, open the dataset page and choose its current CSV resource).

**No single source is guaranteed to contain all seven requested columns** (`date`, `water_level`, `rainfall`, `inflow`, `outflow`, `temperature`, `evaporation`). NWDP reservoir-level data is a sound source for the target, while NASA POWER can supply weather estimates. Inflow/outflow are often absent from public level tables. Do not invent them and do not create a fake inflow/outflow column just to satisfy a schema. If they are unavailable, train with the real columns you do have (e.g. level + rainfall + temperature + evaporation), and let `train.py` select available columns. For real operational work, reservoir-specific inflow/outflow from the operator/CWC would improve the model.

## Correlation matrix: what it does and does not do

A correlation matrix measures how variables move together; it does not combine datasets automatically and it does not prove causation. Combine two datasets by matching **the same date and the same station/coordinate**, after checking units, time zones, missing values and duplicate dates. Only then calculate correlations. The included `train.py` creates `reports/correlation_matrix.png` from the data file currently used for training.

## Prepare a CSV for this application

Minimum columns: `date,water_level`. Optional features: `rainfall,temperature,evaporation,inflow,outflow`. Use one station only, one row per date, ISO dates (`YYYY-MM-DD`), and documented units. Keep genuine missing values missing; don't fill a long gap with fabricated measurements. Before forecasting, the Python service needs at least 31 consecutive usable daily rows and the feature columns listed in `ml-service/models/meta.json`.

For NASA POWER, the existing `prepare_real_data.py` can fetch daily weather when provided a level CSV and coordinates. Example (replace names and coordinates with the actual selected station):

```bash
cd ml-service
python -m pip install -r requirements.txt
python prepare_real_data.py --level-csv /absolute/path/to/one_station_levels.csv --date-col 'Data Acquisition Time' --level-col 'Manual Daily Reservoir water level (m)' --lat 16.57 --lon 79.31
```

The column names above are examples based on a portal preview; use the exact header names in your downloaded CSV. Check the resulting CSV carefully. The script writes `ml-service/data/reservoir_dataset.csv`; make a backup of the bundled demo file first. It joins by date and does not provide real inflow/outflow unless those are independently obtained. Verify NASA units and evaporation interpretation before making claims.

After the validated CSV is in place, train the models from `ml-service`:

```bash
python train.py
```

Then copy the validated CSV to `springboot-app/src/main/resources/data/reservoir_dataset.csv` only if you intentionally use demo auto-loading. Normally, keep `LOAD_DEMO_DATA=false` and import the CSV from the web page. Restart Flask after training so it loads the newly trained models.

## What date is predicted?

The forecast horizon is **7 days**. If the latest real observation is 2026-10-24, the app's target is 2026-10-31. The base date must be a date actually present in your uploaded data; the app must not treat the computer's current date as a measured reservoir reading. If the dataset ends in 2023, the app can only show a historical demonstration for a target in 2023. It cannot honestly predict from October 2026 without recent observations.

The current app predicts one target: water level seven days after the selected base date. It does not produce a separate prediction for every day of the next week. The training setup uses lagged history and available environmental columns to estimate the level change over seven days. The future weather for those seven days is not automatically known or fetched; without forecast weather/inflow inputs, this is a historical-pattern ML estimate, not a reliable flood warning.

## Choose the reservoir and interpret alerts

The bundled demo data does not identify a real reservoir. For the real project, state the selected `Station`/reservoir name in your report, filter the source CSV to that station, and keep its coordinates and level units documented. The app's default alert thresholds in `ml-service/features.py` (178.8 m and 170 m) are demo values, not universal flood/scarcity thresholds. Change them only after checking the official Full Reservoir Level (FRL), Minimum Drawdown Level (MDDL), and any operational thresholds for your selected reservoir. Never present the demo alerts as official warnings.

## MySQL Workbench + run steps on macOS

Prerequisites: MySQL Server running locally, MySQL Workbench, Java 17+, Maven, Python 3.10+. Workbench is a GUI client; it does not itself run the MySQL server.

1. Open MySQL Workbench and connect to your local MySQL Server. Open `mysql_setup.sql` and execute it. Or run `CREATE DATABASE water_level_db;`.
2. In Terminal, check `mysql --version` and `brew services list`. If MySQL Server was installed through Homebrew, start the service using the installed formula name, e.g. `brew services start mysql` (only if that formula is installed). Configure your real MySQL username/password; don't assume the password is `root`.
3. Open VS Code and open the extracted `wlp` folder.
4. Terminal tab 1 — ML service:

```bash
cd ml-service
python3 -m venv .venv
source .venv/bin/activate
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
python app.py
```

Check `http://127.0.0.1:5001/health`. Keep this terminal running.

5. Terminal tab 2 — Spring Boot + MySQL, from the `wlp` folder:

```bash
export DB_USER=root
export DB_PASSWORD='YOUR_ACTUAL_MYSQL_PASSWORD'
export LOAD_DEMO_DATA=false
cd springboot-app
mvn spring-boot:run
```

Replace the credentials with yours. If your MySQL user has no password, set `export DB_PASSWORD=''`. The app creates its tables via JPA. Keep this terminal running.

6. Open http://localhost:8080/upload, upload the prepared real CSV, and confirm the imported row count. Then open `/` for the dashboard, `/predict` to forecast, and `/models` for model evaluation. For actual recent forecasting, make sure the latest date shown matches the latest real observation you downloaded.

7. To stop a service, press `Control+C` in its terminal.

## Important limitations

- This is a student project, not a certified flood warning system.
- A valid station-specific dataset and retraining are required before real-world performance claims.
- Correlation is not causation.
- Missing inflow/outflow must not be fabricated.
- The prediction is seven days after a selected observed date, not automatically “today to seven days from today.”
- A date shown as “today” in the UI is your computer's calendar date; the latest observed date is read from the database and can be older.


## Dashboard and prediction date behavior (corrected)

- An empty MySQL database is shown as empty; the app no longer displays today's date as if it were an observation.
- Dashboard charts show an explanatory message until observations are imported.
- The prediction page lists only observed base dates with at least 30 earlier observations (31 rows including the base date). This avoids browser date-picker minimum/maximum conflicts and prevents selecting dates that cannot be forecast from available history.
- The target date is seven calendar days after the selected base date. It can be later than the last actual observation because it is a forecast, not an observed row.
- A real forecast requires recent observations for one reservoir/station. The included CSV/model assets are demonstration assets and must not be represented as real reservoir measurements.


## Updated ZIP: exact import steps

1. Open `http://localhost:8080/upload`.
2. Upload the bundled `srisailam_water_level_upload.csv` file. It contains `date,water_level` and excludes the invalid zero reading.
3. The importer updates matching dates. If you previously imported the older file and want to remove its invalid zero record, execute this in MySQL Workbench:
   `DELETE FROM water_record WHERE water_level <= 0;`
   If your table name differs, inspect the schema first rather than guessing.
4. Open `/predict`. Choose a base date inside a continuous daily segment; this ZIP will offer eligible dates only. The selected date is the latest *observed* date used as the forecast base, and the target is seven days later.
5. For an October 2026 forecast, this dataset is too old. You must obtain recent genuine observations first. The app will not pretend a historical forecast is today's actual water level.

To retrain locally after replacing the validated CSV:
`cd ml-service && python train.py`
Then restart Flask. This model currently uses water-level history only; it does not use the sparse joined rainfall file.
