package com.waterlevel.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.waterlevel.entity.WaterRecord;
import com.waterlevel.repository.WaterRecordRepository;
import com.waterlevel.service.MlClient;
import com.waterlevel.service.PredictionService;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;

/** REST endpoints used by the charts (and testable in Postman / browser). */
@RestController
@RequestMapping("/api")
public class ApiController {
    private final WaterRecordRepository repo;
    private final MlClient ml;
    private final PredictionService predictionService;

    public ApiController(WaterRecordRepository repo, MlClient ml, PredictionService predictionService) {
        this.repo = repo;
        this.ml = ml;
        this.predictionService = predictionService;
    }

    /** GET /api/history?days=365  -> last N daily records, oldest first */
    @GetMapping("/history")
    public List<WaterRecord> history(@RequestParam(defaultValue = "365") int days) {
        List<WaterRecord> list = new ArrayList<>(
                repo.findAllByOrderByRecordDateDesc(PageRequest.of(0, Math.min(Math.max(days, 1), 5000))));
        Collections.reverse(list);
        return list;
    }

    /** GET /api/metrics -> accuracy table of all models (from the ML service) */
    @GetMapping("/metrics")
    public JsonNode metrics() {
        return ml.metrics();
    }

    /** GET /api/backtest -> actual vs predicted of every model on the unseen test years */
    @GetMapping("/backtest")
    public JsonNode backtest() {
        return ml.backtest();
    }

    /** GET /api/predict?date=2023-06-30&model=all */
    @GetMapping("/predict")
    public ResponseEntity<?> predict(@RequestParam String date, @RequestParam(defaultValue = "all") String model) {
        try {
            return ResponseEntity.ok(predictionService.predict(LocalDate.parse(date), model));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
        }
    }
}
