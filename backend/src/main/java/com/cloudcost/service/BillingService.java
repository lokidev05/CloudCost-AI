package com.cloudcost.service;

import com.cloudcost.model.BillingRecord;
import com.cloudcost.repository.BillingRecordRepository;
import org.apache.commons.csv.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

@Service
public class BillingService {
    private final BillingRecordRepository repository;
    public BillingService(BillingRecordRepository repository) { this.repository = repository; }

    public Map<String,Object> importCsv(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) throw new IllegalArgumentException("Please select a non-empty CSV file.");
        List<BillingRecord> records = new ArrayList<>();
        try (Reader reader = new InputStreamReader(file.getInputStream());
             CSVParser parser = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true)
                 .setIgnoreEmptyLines(true).setTrim(true).build().parse(reader)) {
            Set<String> headers = parser.getHeaderMap().keySet();
            for (String required : List.of("date","provider","service","region","usage","cost","currency")) {
                if (headers.stream().noneMatch(h -> h.equalsIgnoreCase(required)))
                    throw new IllegalArgumentException("Missing required CSV column: " + required);
            }
            for (CSVRecord row : parser) {
                try {
                    String date = value(row, "date");
                    BigDecimal usage = new BigDecimal(value(row, "usage"));
                    BigDecimal cost = new BigDecimal(value(row, "cost"));
                    if (usage.signum() < 0 || cost.signum() < 0) throw new IllegalArgumentException("Negative values are not allowed");
                    records.add(new BillingRecord(LocalDate.parse(date), value(row,"provider"),
                        value(row,"service"), value(row,"region"), usage, cost, value(row,"currency").toUpperCase()));
                } catch (Exception ex) {
                    throw new IllegalArgumentException("Invalid CSV row " + row.getRecordNumber() + ": " + ex.getMessage());
                }
            }
        }
        repository.saveAll(records);
        return Map.of("imported", records.size(), "message", "Billing rows imported successfully.");
    }
    private String value(CSVRecord row, String key) {
        for (String header : row.getParser().getHeaderMap().keySet())
            if (header.equalsIgnoreCase(key)) return row.get(header).trim();
        throw new IllegalArgumentException("Missing " + key);
    }
}
