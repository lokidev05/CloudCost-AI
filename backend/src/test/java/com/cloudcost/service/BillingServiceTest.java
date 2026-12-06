package com.cloudcost.service;

import com.cloudcost.model.BillingRecord;
import com.cloudcost.model.BillingImport;
import com.cloudcost.repository.BillingImportRepository;
import com.cloudcost.repository.BillingRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BillingServiceTest {
    private BillingRecordRepository records;
    private BillingImportRepository imports;
    private BillingService service;

    @BeforeEach
    void setUp() {
        records = mock(BillingRecordRepository.class);
        imports = mock(BillingImportRepository.class);
        when(imports.findBySha256(any())).thenReturn(Optional.empty());
        when(records.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(List.of());
        service = new BillingService(records, imports);
    }

    @Test
    void importsUtf8BomAndCaseInsensitiveHeaders() throws Exception {
        Map<String, Object> result = service.importCsv(csv("\uFEFFDate,Provider,Service,Region,Usage,Cost,Currency\n"
            + "2026-12-01,AWS,Amazon EC2,ap-south-1,3,12.50,usd\n"));

        assertEquals(1, result.get("imported"));
        assertEquals(0, result.get("rejected"));
        verify(records).saveAll(argThat(rows -> toList(rows).size() == 1
            && toList(rows).get(0).getCurrency().equals("USD")
            && toList(rows).get(0).getCost().compareTo(new BigDecimal("12.50")) == 0));
        verify(imports).save(any());
    }

    @Test
    void reportsPartialImportAndRejectedRows() throws Exception {
        Map<String, Object> result = service.importCsv(csv(header()
            + "2026-12-01,AWS,Amazon EC2,ap-south-1,3,12.50,USD\n"
            + "2026-12-02,AWS,,ap-south-1,3,4.00,USD\n"));

        assertEquals(1, result.get("imported"));
        assertEquals(1, result.get("rejected"));
        assertTrue(((List<?>) result.get("errors")).get(0).toString().contains("service is required"));
        verify(records).saveAll(argThat(rows -> toList(rows).size() == 1));
    }

    @Test
    void rejectsMissingAndIncorrectRequiredColumnsBeforeSaving() {
        CsvImportException missing = assertThrows(CsvImportException.class,
            () -> service.importCsv(csv("date,provider,service,region,usage,cost\n")));
        assertTrue(missing.getMessage().contains("currency"));
        assertThrows(CsvImportException.class, () -> service.importCsv(csv(
            "date,provider,product,region,usage,cost,currency\n2026-12-01,AWS,EC2,west,1,2,USD\n")));
        verify(records, never()).saveAll(any());
    }

    @Test
    void reportsMissingValuesBadDatesAndInvalidAmountsWithoutPersistingInvalidRows() throws Exception {
        Map<String, Object> result = service.importCsv(csv(header()
            + "2026-12-01,AWS,,ap-south-1,3,12.50,USD\n"
            + "2026-99-40,AWS,RDS,ap-south-1,3,12.50,USD\n"
            + "2026-12-02,AWS,S3,ap-south-1,-3,-1,USD\n"
            + "2026-12-03,AWS,S3,ap-south-1,abc,1,USD\n"
            + "2026-12-04,AWS,S3,ap-south-1,1,100000000000000,USD\n"));

        assertEquals(0, result.get("imported"));
        assertEquals(5, result.get("rejected"));
        assertTrue(((List<?>) result.get("errors")).get(1).toString().contains("YYYY-MM-DD"));
        assertTrue(((List<?>) result.get("errors")).get(4).toString().contains("supported precision"));
        assertEquals("No billing rows were imported. Review the rejected rows.", result.get("message"));
        verify(records, never()).saveAll(any());
        verify(imports, never()).save(any());
    }

    @Test
    void rejectsNegativeCostsAndMalformedColumnCounts() throws Exception {
        Map<String, Object> result = service.importCsv(csv(header()
            + "2026-12-01,AWS,EC2,ap-south-1,2,-1,USD\n"
            + "2026-12-02,AWS,EC2,ap-south-1,2,3,USD,unexpected\n"));

        assertEquals(0, result.get("imported"));
        assertEquals(2, result.get("rejected"));
        verify(records, never()).saveAll(any());
    }

    @Test
    void reportsMalformedCsvQuotingWithoutImportingParsedRows() {
        MockMultipartFile malformed = csv(header() + "\"2026-12-01,AWS,EC2,west,1,2,USD\n");

        CsvImportException error = assertThrows(CsvImportException.class, () -> service.importCsv(malformed));

        assertTrue(error.getMessage().contains("could not be parsed"));
        assertEquals(1, error.getRejected());
        verify(records, never()).saveAll(any());
    }

    @Test
    void rejectsEmptyFilesAndHeaderOnlyFiles() {
        assertThrows(CsvImportException.class, () -> service.importCsv(new MockMultipartFile(
            "file", "empty.csv", "text/csv", new byte[0])));
        assertThrows(CsvImportException.class, () -> service.importCsv(csv(header())));
        verify(records, never()).saveAll(any());
    }

    @Test
    void rejectsOversizedFilesAndTooManyRows() {
        byte[] oversized = new byte[10 * 1024 * 1024 + 1];
        CsvImportException tooLarge = assertThrows(CsvImportException.class,
            () -> service.importCsv(new MockMultipartFile("file", "large.csv", "text/csv", oversized)));
        assertTrue(tooLarge.getMessage().contains("10 MB"));

        StringBuilder manyRows = new StringBuilder(header());
        for (int i = 0; i < 50_001; i++) manyRows.append("2026-12-01,AWS,EC2,west,1,1,USD\n");
        CsvImportException tooMany = assertThrows(CsvImportException.class, () -> service.importCsv(csv(manyRows.toString())));
        assertTrue(tooMany.getMessage().contains("50,000"));
        verify(records, never()).saveAll(any());
    }

    @Test
    void preventsDuplicateFileAndDuplicateRows() throws Exception {
        MockMultipartFile upload = csv(header() + "2026-12-01,AWS,EC2,west,1,1,USD\n");
        when(imports.findBySha256(any())).thenReturn(Optional.of(new BillingImport("a".repeat(64), 2, 1)));
        assertThrows(DuplicateImportException.class, () -> service.importCsv(upload));
        verify(records, never()).saveAll(any());

        when(imports.findBySha256(any())).thenReturn(Optional.empty());
        Map<String, Object> result = service.importCsv(csv(header()
            + "2026-12-01,AWS,EC2,west,1,1,USD\n"
            + "2026-12-01,AWS,EC2,west,1.0,1.00,USD\n"));
        assertEquals(1, result.get("imported"));
        assertEquals(1, result.get("rejected"));
        verify(records).saveAll(argThat(rows -> toList(rows).size() == 1));
    }

    @Test
    void rejectsRecordsAlreadyStoredInTheDatabase() throws Exception {
        BillingRecord existing = new BillingRecord(LocalDate.parse("2026-12-01"), "AWS", "EC2", "west",
            BigDecimal.ONE, BigDecimal.ONE, "USD");
        when(records.findByDateBetweenOrderByDateAsc(any(), any())).thenReturn(List.of(existing));

        Map<String, Object> result = service.importCsv(csv(header()
            + "2026-12-01,AWS,EC2,west,1.0,1.00,USD\n"));

        assertEquals(0, result.get("imported"));
        assertEquals(1, result.get("rejected"));
        assertTrue(((List<?>) result.get("errors")).get(0).toString().contains("already exists"));
        verify(records, never()).saveAll(any());
    }

    private MockMultipartFile csv(String text) {
        return new MockMultipartFile("file", "billing.csv", "text/csv", text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private String header() { return "date,provider,service,region,usage,cost,currency\n"; }

    private static List<BillingRecord> toList(Iterable<BillingRecord> iterable) {
        List<BillingRecord> rows = new ArrayList<>();
        iterable.forEach(rows::add);
        return rows;
    }
}
