package com.cloudcost.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "billing_imports", uniqueConstraints = @UniqueConstraint(
    name = "uk_billing_import_sha256", columnNames = "sha256"))
public class BillingImport {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 64)
    private String sha256;
    @Column(name = "imported_count", nullable = false)
    private int importedCount;
    @Column(name = "rejected_count", nullable = false)
    private int rejectedCount;
    @Column(name = "imported_at", nullable = false)
    private LocalDateTime importedAt;

    protected BillingImport() {}

    public BillingImport(String sha256, int importedCount, int rejectedCount) {
        this.sha256 = sha256;
        this.importedCount = importedCount;
        this.rejectedCount = rejectedCount;
        this.importedAt = LocalDateTime.now();
    }

    public int getImportedCount() { return importedCount; }
    public int getRejectedCount() { return rejectedCount; }
}
