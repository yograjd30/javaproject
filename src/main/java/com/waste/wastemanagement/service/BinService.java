package com.waste.wastemanagement.service;

import com.waste.wastemanagement.model.BinReading;
import com.waste.wastemanagement.repository.BinReadingRepository;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class BinService {

    public static final double OVERFLOW_WARNING_HOURS = 6.0;

    private final BinReadingRepository readingRepository;

    public BinService(BinReadingRepository readingRepository) {
        this.readingRepository = readingRepository;
    }

    public List<Map<String, Object>> getAllBinPredictions() {
        List<BinReading> all = readingRepository.findAllByOrderByRecordedAtAsc();
        Map<String, List<BinReading>> byBin = new LinkedHashMap<>();
        for (BinReading r : all) {
            byBin.computeIfAbsent(r.getBinId(), k -> new ArrayList<>()).add(r);
        }

        List<Map<String, Object>> results = new ArrayList<>();
        for (Map.Entry<String, List<BinReading>> entry : byBin.entrySet()) {
            results.add(computePrediction(entry.getKey(), entry.getValue()));
        }

        // Flagged bins (expected full within 6h) first, then soonest overflow
        results.sort(Comparator
                .comparing((Map<String, Object> m) -> !Boolean.TRUE.equals(m.get("overflowSoon")))
                .thenComparing(m -> m.get("hoursUntilFull") instanceof Number n ? n.doubleValue() : Double.MAX_VALUE));
        return results;
    }

    public Map<String, Object> addReading(String binId, double fillPercent, boolean emptied) {
        List<BinReading> existing = readingRepository.findByBinIdOrderByRecordedAtAsc(binId);
        if (existing.isEmpty()) {
            throw new IllegalArgumentException("Bin not found: " + binId);
        }
        BinReading template = existing.get(existing.size() - 1);
        double clamped = emptied ? 0.0 : Math.max(0.0, Math.min(100.0, fillPercent));

        BinReading next = new BinReading(
                null,
                template.getBinId(),
                template.getBinName(),
                template.getWasteType(),
                template.getLatitude(),
                template.getLongitude(),
                clamped,
                LocalDateTime.now(),
                emptied,
                true
        );
        readingRepository.save(next);
        existing.add(next);
        return computePrediction(binId, existing);
    }

    private Map<String, Object> computePrediction(String binId, List<BinReading> readings) {
        BinReading latest = readings.get(readings.size() - 1);

        // Keep only readings since the last emptying event (inclusive of the emptying point)
        int lastEmptyIdx = -1;
        for (int i = 0; i < readings.size(); i++) {
            if (readings.get(i).isEmptied()) {
                lastEmptyIdx = i;
            }
        }
        List<BinReading> window = lastEmptyIdx >= 0
                ? readings.subList(lastEmptyIdx, readings.size())
                : readings;

        double currentFill = latest.getFillPercent();
        Double ratePerHour = null;
        Double hoursUntilFull = null;
        String predictionLabel = "not enough data";
        boolean overflowSoon = false;

        if (currentFill >= 100.0) {
            hoursUntilFull = 0.0;
            predictionLabel = "full now";
            overflowSoon = true;
        } else if (window.size() >= 2) {
            BinReading first = window.get(0);
            double deltaFill = latest.getFillPercent() - first.getFillPercent();
            double deltaHours = Duration.between(first.getRecordedAt(), latest.getRecordedAt()).toMinutes() / 60.0;

            if (deltaHours > 0.0 && deltaFill > 0.0) {
                ratePerHour = Math.round((deltaFill / deltaHours) * 10.0) / 10.0;
                double rawHours = (100.0 - currentFill) / (deltaFill / deltaHours);
                hoursUntilFull = Math.round(rawHours * 10.0) / 10.0;
                predictionLabel = "full in " + hoursUntilFull + " hours";
                overflowSoon = hoursUntilFull <= OVERFLOW_WARNING_HOURS;
            }
        }

        Map<String, Object> map = new LinkedHashMap<>();
        map.put("binId", binId);
        map.put("binName", latest.getBinName());
        map.put("wasteType", latest.getWasteType());
        map.put("latitude", latest.getLatitude());
        map.put("longitude", latest.getLongitude());
        map.put("currentFill", Math.round(currentFill * 10.0) / 10.0);
        map.put("ratePerHour", ratePerHour);
        map.put("hoursUntilFull", hoursUntilFull);
        map.put("predictionLabel", predictionLabel);
        map.put("overflowSoon", overflowSoon);
        map.put("readingsSinceEmpty", window.size());
        map.put("lastReadingAt", latest.getRecordedAt().toString());
        map.put("simulated", true);
        return map;
    }
}
