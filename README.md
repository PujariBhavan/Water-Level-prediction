# Water Level Prediction — Spring Boot + Flask + MySQL

**Start here:** read [`REAL_DATA_AND_SETUP.md`](REAL_DATA_AND_SETUP.md) for official data sources, MySQL Workbench setup, Mac run commands, and the forecast-date explanation.

This project combines a Spring Boot/Thymeleaf UI, a Flask ML service, and MySQL. It forecasts the reservoir water level 7 days after a selected observed date.

**Dataset warning:** the CSV bundled in the ZIP is synthetic demo data (2012–2023), not measurements from a named reservoir. The included pre-trained models and metrics are based on that synthetic data and must not be described as real-world results. By default, the application no longer silently imports the demo CSV into MySQL. Download real measurements for one named station from the official NWDP portal, prepare/validate a CSV, upload it, and retrain the models before claiming real-data performance.

Official sources:
- Andhra Pradesh reservoir levels: https://nwdp.nwic.gov.in/en/dataset/reservoir-water-level-manual-daily-andhra-pradesh-surface-water-department
- CWC reservoir levels: https://nwdp.nwic.gov.in/en/dataset/reservoir-water-level-manual-daily-centre-water-commission_cwc
- NASA POWER daily weather: https://power.larc.nasa.gov/docs/services/api/temporal/daily/

The model requires a consistent station-specific time series. If inflow/outflow are not present in real source data, do not invent them; retrain with the available genuine features.


## Predict tab fix in this version

Use the bundled `srisailam_water_level_upload.csv` (date, water_level), not the sparse 917-row joined rainfall file. The models were retrained on real historical water-level data only, using uninterrupted daily segments and a chronological holdout. The prediction service checks gaps and only offers eligible base dates. Current forecasts still require recent real observations; this dataset ends in 2025. Flood/scarcity alerts are disabled until verified Srisailam operating thresholds are configured.
