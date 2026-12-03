package com.waterlevel.service;

import com.waterlevel.entity.WaterRecord;
import com.waterlevel.repository.WaterRecordRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Reads a CSV (date, water_level, rainfall, inflow, outflow, temperature, evaporation) and saves/updates rows. */
@Service
public class CsvImportService {
    private final WaterRecordRepository repo;

    public CsvImportService(WaterRecordRepository repo) {
        this.repo = repo;
    }

    @Transactional
    public int importCsv(InputStream in) throws IOException {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String headerLine = br.readLine();
            if (headerLine == null) throw new IllegalArgumentException("Empty file");
            String[] header = headerLine.replace("\uFEFF", "").split(",");
            Map<String, Integer> idx = new HashMap<>();
            for (int i = 0; i < header.length; i++) idx.put(header[i].trim().toLowerCase(), i);
            if (!idx.containsKey("water_level") && idx.containsKey("water_level_m"))
                idx.put("water_level", idx.get("water_level_m"));
            if (!idx.containsKey("rainfall") && idx.containsKey("rainfall_mm"))
                idx.put("rainfall", idx.get("rainfall_mm"));
            if (!idx.containsKey("date") || !idx.containsKey("water_level"))
                throw new IllegalArgumentException("CSV must contain date and water_level (or water_level_m).");

            // load existing dates once so we can update instead of failing on duplicates
            Map<LocalDate, WaterRecord> existing = new HashMap<>();
            for (WaterRecord r : repo.findAll()) existing.put(r.getRecordDate(), r);

            List<WaterRecord> batch = new ArrayList<>();
            String line;
            while ((line = br.readLine()) != null) {
                if (line.isBlank()) continue;
                String[] p = line.split(",", -1);
                LocalDate d = parseDate(get(p, idx, "date"));
                Double level = num(get(p, idx, "water_level"));
                // Zero/negative reservoir levels are invalid for this Srisailam dataset and are treated as missing.
                if (d == null || level == null || level <= 0) continue;
                WaterRecord r = existing.getOrDefault(d, new WaterRecord());
                r.setRecordDate(d);
                r.setWaterLevel(level);
                // Optional fields are updated only when the CSV supplies a real numeric value.
                // This prevents a water-level-only or sparse CSV from erasing previously stored
                // rainfall/inflow/outflow values by replacing them with NULL.
                setOptional(get(p, idx, "rainfall"), r::setRainfall);
                setOptional(get(p, idx, "inflow"), r::setInflow);
                setOptional(get(p, idx, "outflow"), r::setOutflow);
                setOptional(get(p, idx, "temperature"), r::setTemperature);
                setOptional(get(p, idx, "evaporation"), r::setEvaporation);
                existing.put(d, r);
                batch.add(r);
            }
            repo.saveAll(batch);
            return batch.size();
        }
    }

    private static String get(String[] p, Map<String, Integer> idx, String col) {
        Integer i = idx.get(col);
        return (i == null || i >= p.length) ? null : p[i].trim();
    }

    private static void setOptional(String raw, java.util.function.Consumer<Double> setter) {
        Double value = num(raw);
        if (value != null) setter.accept(value);
    }

    private static Double num(String s) {
        if (s == null || s.isEmpty() || s.equalsIgnoreCase("nan") || s.equalsIgnoreCase("null")) return null;
        try { return Double.valueOf(s); } catch (NumberFormatException e) { return null; }
    }

    private static LocalDate parseDate(String s) {
        if (s == null) return null;
        for (String f : new String[]{"yyyy-MM-dd", "dd-MM-yyyy", "dd/MM/yyyy"}) {
            try { return LocalDate.parse(s, DateTimeFormatter.ofPattern(f)); } catch (Exception ignored) { }
        }
        return null;
    }
}
