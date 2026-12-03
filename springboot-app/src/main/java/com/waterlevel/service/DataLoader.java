package com.waterlevel.service;

import com.waterlevel.repository.WaterRecordRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import java.io.InputStream;

/** Demo data is opt-in. Real-data projects must not silently mix synthetic rows into MySQL. */
@Component
public class DataLoader implements CommandLineRunner {
    private final WaterRecordRepository repo;
    private final CsvImportService importer;
    @Value("${app.load-demo-data:false}") private boolean loadDemoData;
    public DataLoader(WaterRecordRepository repo, CsvImportService importer) { this.repo = repo; this.importer = importer; }
    @Override public void run(String... args) throws Exception {
        if (!loadDemoData || repo.count() > 0) {
            System.out.println(">>> Auto-loading synthetic demo data is disabled. Import your selected reservoir CSV from /upload.");
            return;
        }
        try (InputStream in = new ClassPathResource("data/reservoir_dataset.csv").getInputStream()) {
            int n = importer.importCsv(in);
            System.out.println(">>> Loaded " + n + " SYNTHETIC demo rows. Do not use these as real reservoir observations.");
        }
    }
}
