package com.cloudcost.service;

import com.cloudcost.model.BillingImport;
import com.cloudcost.model.BillingRecord;
import com.cloudcost.repository.BillingImportRepository;
import com.cloudcost.repository.BillingRecordRepository;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.charset.CodingErrorAction;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Service
public class BillingService {
    private static final long MAX_FILE_BYTES = 10L * 1024 * 1024;
    private static final int MAX_DATA_ROWS = 50_000;
    private static final int MAX_RETURNED_ERRORS = 100;
    private static final List<String> REQUIRED_HEADERS =
        List.of("date", "provider", "service", "region", "usage", "cost", "currency");

    private final BillingRecordRepository repository;
    private final BillingImportRepository imports;

    public BillingService(BillingRecordRepository repository, BillingImportRepository imports) {
        this.repository = repository;
        this.imports = imports;
    }

    @Transactional
    public Map<String, Object> importCsv(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new CsvImportException("Please select a non-empty CSV file.", 0);
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new CsvImportException("CSV files must be 10 MB or smaller.", 0);
        }

        byte[] content = file.getBytes();
        String sha256 = sha256(content);
        Optional<BillingImport> previousImport = imports.findBySha256(sha256);
        if (previousImport.isPresent()) {
            BillingImport previous = previousImport.get();
            throw new DuplicateImportException(previous.getImportedCount() + previous.getRejectedCount());
        }

        List<ParsedRow> candidates = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        Set<RecordKey> fileKeys = new HashSet<>();
        Map<String, String> headers = new HashMap<>();
        int rowsSeen = 0;
        try (BufferedReader reader = utf8Reader(content);
             CSVParser parser = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true)
                 .setIgnoreEmptyLines(true).setTrim(true).build().parse(reader)) {
            for (String header : parser.getHeaderMap().keySet()) {
                String normalized = header.trim().toLowerCase(Locale.ROOT);
                if (normalized.isEmpty()) throw new CsvImportException("CSV column names cannot be empty.", 0);
                if (headers.putIfAbsent(normalized, header) != null) {
                    throw new CsvImportException("CSV contains duplicate column names.", 0);
                }
            }
            for (String required : REQUIRED_HEADERS) {
                if (!headers.containsKey(required)) {
                    throw new CsvImportException("Missing required CSV column: " + required, 0);
                }
            }

            int rowCount = 0;
            for (CSVRecord row : parser) {
                rowCount++;
                rowsSeen = rowCount;
                if (rowCount > MAX_DATA_ROWS) {
                    throw new CsvImportException("CSV files may contain at most 50,000 data rows.", rowCount);
                }
                long rowNumber = row.getRecordNumber() + 1;
                if (!row.isConsistent()) {
                    errors.add("Row " + rowNumber + ": expected " + headers.size() + " columns.");
                    continue;
                }
                try {
                    String dateText = requiredValue(row, headers, "date", rowNumber);
                    LocalDate date;
                    try {
                        date = LocalDate.parse(dateText);
                    } catch (DateTimeParseException ex) {
                        throw rowError(rowNumber, "date must use YYYY-MM-DD format");
                    }
                    String provider = requiredValue(row, headers, "provider", rowNumber);
                    String service = requiredValue(row, headers, "service", rowNumber);
                    String region = requiredValue(row, headers, "region", rowNumber);
                    String currency = requiredValue(row, headers, "currency", rowNumber).toUpperCase(Locale.ROOT);
                    if (provider.length() > 40) throw rowError(rowNumber, "provider is longer than 40 characters");
                    if (service.length() > 120) throw rowError(rowNumber, "service is longer than 120 characters");
                    if (region.length() > 80) throw rowError(rowNumber, "region is longer than 80 characters");
                    if (!currency.matches("[A-Z]{3}")) throw rowError(rowNumber, "currency must be a three-letter code");

                    BigDecimal usage = decimal(requiredValue(row, headers, "usage", rowNumber), "usage", rowNumber);
                    BigDecimal cost = decimal(requiredValue(row, headers, "cost", rowNumber), "cost", rowNumber);
                    if (usage.signum() < 0) throw rowError(rowNumber, "usage cannot be negative");
                    if (cost.signum() < 0) throw rowError(rowNumber, "cost cannot be negative");

                    BillingRecord record = new BillingRecord(date, provider, service, region, usage, cost, currency);
                    RecordKey key = RecordKey.of(record);
                    if (!fileKeys.add(key)) {
                        errors.add("Row " + rowNumber + ": duplicate billing record in this CSV file.");
                        continue;
                    }
                    candidates.add(new ParsedRow(rowNumber, record, key));
                } catch (CsvRowException ex) {
                    errors.add(ex.getMessage());
                } catch (RuntimeException ex) {
                    errors.add("Row " + rowNumber + ": invalid date, number, or value in a required column.");
                }
            }
            if (rowCount == 0) throw new CsvImportException("CSV file contains a header but no billing rows.", 0);
        } catch (CsvImportException ex) {
            throw ex;
        } catch (IOException | UncheckedIOException | IllegalArgumentException ex) {
            throw new CsvImportException("CSV could not be parsed. Check its encoding, quoting, and row formatting.",
                Math.max(1, rowsSeen + 1));
        }

        Set<RecordKey> existingKeys = new HashSet<>();
        if (!candidates.isEmpty()) {
            LocalDate start = candidates.stream().map(row -> row.record().getDate()).min(LocalDate::compareTo).orElseThrow();
            LocalDate end = candidates.stream().map(row -> row.record().getDate()).max(LocalDate::compareTo).orElseThrow();
            repository.findByDateBetweenOrderByDateAsc(start, end).stream()
                .map(RecordKey::of).forEach(existingKeys::add);
        }

        List<BillingRecord> accepted = new ArrayList<>();
        for (ParsedRow candidate : candidates) {
            if (existingKeys.contains(candidate.key())) {
                errors.add("Row " + candidate.rowNumber() + ": billing record already exists.");
            } else {
                accepted.add(candidate.record());
                existingKeys.add(candidate.key());
            }
        }

        if (!accepted.isEmpty()) {
            imports.save(new BillingImport(sha256, accepted.size(), errors.size()));
            repository.saveAll(accepted);
        }

        int rejected = errors.size();
        List<String> visibleErrors = errors.stream().limit(MAX_RETURNED_ERRORS).toList();
        String message = rejected == 0 ? "Billing rows imported successfully."
            : accepted.isEmpty() ? "No billing rows were imported. Review the rejected rows."
            : "Import completed with rejected rows. Review the row details.";
        return Map.of("imported", accepted.size(), "rejected", rejected, "errors", visibleErrors,
            "errorsTruncated", rejected > visibleErrors.size(), "message", message);
    }

    private BufferedReader utf8Reader(byte[] content) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(
            new ByteArrayInputStream(content), StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)));
        reader.mark(1);
        if (reader.read() != '\uFEFF') reader.reset();
        return reader;
    }

    private String requiredValue(CSVRecord row, Map<String, String> headers, String key, long rowNumber) {
        String value = row.get(headers.get(key)).trim();
        if (value.isEmpty()) throw rowError(rowNumber, key + " is required");
        return value;
    }

    private BigDecimal decimal(String value, String column, long rowNumber) {
        try {
            BigDecimal number = new BigDecimal(value);
            BigDecimal scaled = number.setScale(4, RoundingMode.UNNECESSARY);
            if (scaled.precision() > 18) throw rowError(rowNumber, column + " exceeds the supported precision");
            return scaled;
        } catch (NumberFormatException | ArithmeticException ex) {
            throw rowError(rowNumber, column + " must be a valid number with at most four decimal places");
        }
    }

    private CsvRowException rowError(long rowNumber, String message) {
        return new CsvRowException("Row " + rowNumber + ": " + message + ".");
    }

    private String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private record ParsedRow(long rowNumber, BillingRecord record, RecordKey key) {}
    private record RecordKey(LocalDate date, String provider, String service, String region,
                             BigDecimal usage, BigDecimal cost, String currency) {
        static RecordKey of(BillingRecord record) {
            return new RecordKey(record.getDate(), record.getProvider(), record.getService(), record.getRegion(),
                record.getUsageAmount().stripTrailingZeros(), record.getCost().stripTrailingZeros(),
                record.getCurrency().toUpperCase(Locale.ROOT));
        }
    }
    private static class CsvRowException extends RuntimeException {
        CsvRowException(String message) { super(message); }
    }
}
