package com.waterlevel.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.waterlevel.entity.WaterRecord;
import com.waterlevel.repository.PredictionLogRepository;
import com.waterlevel.repository.WaterRecordRepository;
import com.waterlevel.service.AlertUtil;
import com.waterlevel.service.CsvImportService;
import com.waterlevel.service.MlClient;
import com.waterlevel.service.PredictionService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.*;

/** Serves the Thymeleaf pages: dashboard, predict, models comparison, upload. */
@Controller
public class WebController {
    public record ModelRow(String name, double mae, double rmse, double r2, double mape,
                           double alertAccuracy, double seconds, boolean best, boolean baseline) {}

    private final WaterRecordRepository repo;
    private final PredictionLogRepository logs;
    private final MlClient ml;
    private final PredictionService predictionService;
    private final CsvImportService importer;

    public WebController(WaterRecordRepository repo, PredictionLogRepository logs, MlClient ml,
                         PredictionService predictionService, CsvImportService importer) {
        this.repo = repo;
        this.logs = logs;
        this.ml = ml;
        this.predictionService = predictionService;
        this.importer = importer;
    }

    @GetMapping("/")
    public String dashboard(Model model) {
        Optional<WaterRecord> latest = repo.findFirstByOrderByRecordDateDesc();
        model.addAttribute("count", repo.count());
        model.addAttribute("latest", latest.orElse(null));
        model.addAttribute("alert", latest.map(r -> AlertUtil.alertFor(r.getWaterLevel())).orElse("NO DATA"));
        model.addAttribute("first", repo.findFirstByOrderByRecordDateAsc().map(WaterRecord::getRecordDate).orElse(null));
        model.addAttribute("recent", logs.findTop12ByOrderByIdDesc());
        return "index";
    }

    @GetMapping("/models")
    public String models(Model model) {
        try {
            JsonNode m = ml.metrics();
            String best = m.get("best_model").asText();
            List<ModelRow> rows = new ArrayList<>();
            Iterator<Map.Entry<String, JsonNode>> it = m.get("results").fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> e = it.next();
                JsonNode v = e.getValue();
                rows.add(new ModelRow(e.getKey(), v.get("MAE").asDouble(), v.get("RMSE").asDouble(),
                        v.get("R2").asDouble(), v.get("MAPE").asDouble(),
                        v.has("alert_accuracy") ? v.get("alert_accuracy").asDouble() * 100 : 0,
                        v.has("train_seconds") ? v.get("train_seconds").asDouble() : 0,
                        e.getKey().equals(best), e.getKey().startsWith("Naive")));
            }
            model.addAttribute("rows", rows);
            model.addAttribute("best", best);
            model.addAttribute("horizon", m.get("horizon_days").asInt());
            model.addAttribute("trainRows", m.get("train_rows").asInt());
            model.addAttribute("testRows", m.get("test_rows").asInt());
        } catch (Exception e) {
            model.addAttribute("error", "ML service not reachable at port 5001. Start it from ml-service with: python app.py  (" + e.getMessage() + ")");
        }
        return "models";
    }

    @GetMapping("/predict")
    public String predictForm(Model model) {
        fillPredictPage(model, null);
        return "predict";
    }

    @PostMapping("/predict")
    public String predict(@RequestParam String date, @RequestParam(defaultValue = "all") String modelName, Model model) {
        fillPredictPage(model, date);
        try {
            model.addAttribute("result", predictionService.predict(LocalDate.parse(date), modelName));
        } catch (Exception e) {
            model.addAttribute("error", e.getMessage());
        }
        model.addAttribute("recent", logs.findTop12ByOrderByIdDesc());
        return "predict";
    }

    private void fillPredictPage(Model model, String chosenDate) {
        List<WaterRecord> observations = repo.findAllByOrderByRecordDateAsc();
        boolean hasData = !observations.isEmpty();
        LocalDate last = hasData ? observations.get(observations.size() - 1).getRecordDate() : null;
        LocalDate first = hasData ? observations.get(0).getRecordDate() : null;
        // PredictionService needs at least 31 observed rows ending exactly on the selected base date.
        // Offer only dates that actually exist and have at least 30 earlier observations.
        List<String> allowedDates = new ArrayList<>();
        // Offer only base dates with at least 30 immediately preceding calendar days present.
        for (int i = 30; i < observations.size(); i++) {
            boolean consecutive = true;
            for (int j = i - 30; j <= i; j++) {
                if (j > 0 && !observations.get(j).getRecordDate().equals(
                        observations.get(j - 1).getRecordDate().plusDays(1))) {
                    consecutive = false;
                    break;
                }
            }
            if (consecutive) allowedDates.add(observations.get(i).getRecordDate().toString());
        }
        String defaultDate = chosenDate;
        if (defaultDate == null || !allowedDates.contains(defaultDate)) {
            defaultDate = allowedDates.isEmpty() ? "" : allowedDates.get(allowedDates.size() - 1);
        }
        model.addAttribute("hasData", hasData);
        model.addAttribute("hasEnoughHistory", !allowedDates.isEmpty());
        model.addAttribute("allowedDates", allowedDates);
        model.addAttribute("firstDate", first);
        model.addAttribute("latestDate", last);
        model.addAttribute("today", LocalDate.now());
        model.addAttribute("dataStale", last == null || last.isBefore(LocalDate.now().minusDays(30)));
        model.addAttribute("date", defaultDate);
        model.addAttribute("modelNames", List.of("all", "Linear Regression", "Random Forest", "XGBoost", "LightGBM"));
        model.addAttribute("recent", logs.findTop12ByOrderByIdDesc());
    }

    @GetMapping("/upload")
    public String uploadForm() {
        return "upload";
    }

    @PostMapping("/upload")
    public String upload(@RequestParam("file") MultipartFile file, Model model) {
        try {
            int n = importer.importCsv(file.getInputStream());
            model.addAttribute("message", n + " rows imported / updated. Total records in database: " + repo.count());
        } catch (Exception e) {
            model.addAttribute("error", "Import failed: " + e.getMessage());
        }
        return "upload";
    }
}
