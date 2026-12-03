package com.waterlevel.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.waterlevel.entity.PredictionLog;
import com.waterlevel.entity.WaterRecord;
import com.waterlevel.repository.PredictionLogRepository;
import com.waterlevel.repository.WaterRecordRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

@Service
public class PredictionService {
    public record ModelPrediction(String model, double predictedLevel, String alert) {}
    public record PredictionResult(double currentLevel, String currentDate, String targetDate,
                                   int horizonDays, String bestModel, List<ModelPrediction> predictions) {}

    private final WaterRecordRepository records;
    private final PredictionLogRepository logs;
    private final MlClient ml;

    public PredictionService(WaterRecordRepository records, PredictionLogRepository logs, MlClient ml) {
        this.records = records;
        this.logs = logs;
        this.ml = ml;
    }

    /** Takes the last 45 days up to baseDate from MySQL, asks the ML service, stores and returns the answer. */
    public PredictionResult predict(LocalDate baseDate, String model) {
        WaterRecord latest = records.findFirstByOrderByRecordDateDesc()
                .orElseThrow(() -> new IllegalArgumentException("No historical observations are loaded. Import a CSV first."));
        if (baseDate.isAfter(latest.getRecordDate())) {
            throw new IllegalArgumentException("You selected " + baseDate + ", but the latest observation in the database is "
                    + latest.getRecordDate() + ". Upload recent real observations first; the model cannot treat missing future measurements as actual data.");
        }
        List<WaterRecord> all = records.findAllByOrderByRecordDateAsc();
        int baseIndex = -1;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).getRecordDate().equals(baseDate)) { baseIndex = i; break; }
        }
        if (baseIndex < 0) {
            throw new IllegalArgumentException("There is no observation exactly on " + baseDate
                    + ". Select a date that exists in the dataset or import the missing observation.");
        }
        // Only send a truly consecutive daily run ending on the selected base date.
        List<WaterRecord> rows = new ArrayList<>();
        rows.add(all.get(baseIndex));
        LocalDate expected = baseDate;
        for (int i = baseIndex - 1; i >= 0 && rows.size() < 45; i--) {
            LocalDate d = all.get(i).getRecordDate();
            if (!d.equals(expected.minusDays(1))) break;
            rows.add(all.get(i));
            expected = d;
        }
        Collections.reverse(rows); // oldest -> newest
        if (rows.size() < 31) {
            throw new IllegalArgumentException("Only " + rows.size() + " consecutive daily observations are available ending on "
                    + baseDate + ". Choose a date with at least 31 consecutive daily observations.");
        }

        List<Map<String, Object>> history = new ArrayList<>();
        for (WaterRecord r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("date", r.getRecordDate().toString());
            m.put("water_level", r.getWaterLevel());
            m.put("rainfall", r.getRainfall());
            m.put("inflow", r.getInflow());
            m.put("outflow", r.getOutflow());
            m.put("temperature", r.getTemperature());
            m.put("evaporation", r.getEvaporation());
            history.add(m);
        }

        JsonNode res = ml.predict(model, history);
        List<ModelPrediction> list = new ArrayList<>();
        LocalDate base = LocalDate.parse(res.get("current_date").asText());
        LocalDate target = LocalDate.parse(res.get("target_date").asText());
        for (JsonNode p : res.get("predictions")) {
            ModelPrediction mp = new ModelPrediction(p.get("model").asText(),
                    p.get("predicted_level").asDouble(), p.get("alert").asText());
            list.add(mp);

            PredictionLog log = new PredictionLog();
            log.setBaseDate(base);
            log.setTargetDate(target);
            log.setModelName(mp.model());
            log.setCurrentLevel(res.get("current_level").asDouble());
            log.setPredictedLevel(mp.predictedLevel());
            log.setAlertStatus(mp.alert());
            logs.save(log);
        }
        return new PredictionResult(res.get("current_level").asDouble(), base.toString(), target.toString(),
                res.get("horizon_days").asInt(), res.get("best_model").asText(), list);
    }
}
