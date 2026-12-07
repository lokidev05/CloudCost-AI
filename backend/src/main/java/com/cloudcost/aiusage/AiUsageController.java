package com.cloudcost.aiusage;

import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
@RequestMapping("/api/v1/ai")
public class AiUsageController {
    private final AiUsageIngestionService ingestion;
    public AiUsageController(AiUsageIngestionService ingestion) { this.ingestion=ingestion; }

    @PostMapping("/usage-events/batch")
    public ResponseEntity<AiBatchIngestionResult> ingestUsage(@Valid @RequestBody AiUsageBatchRequest request) {
        return ResponseEntity.ok(ingestion.ingest(request));
    }
    @PostMapping("/cost-observations/batch")
    public ResponseEntity<AiBatchIngestionResult> ingestCosts(@Valid @RequestBody AiCostBatchRequest request) {
        return ResponseEntity.ok(ingestion.ingest(request));
    }
    @PostMapping("/pricing-snapshots/batch")
    public ResponseEntity<AiBatchIngestionResult> ingestPricing(@Valid @RequestBody AiPricingBatchRequest request) {
        return ResponseEntity.ok(ingestion.ingest(request));
    }
    @PostMapping("/allowance-observations/batch")
    public ResponseEntity<AiBatchIngestionResult> ingestAllowances(@Valid @RequestBody AiAllowanceBatchRequest request) {
        return ResponseEntity.ok(ingestion.ingest(request));
    }
    @PostMapping("/subscription-fee-observations/batch")
    public ResponseEntity<AiBatchIngestionResult> ingestSubscriptionFees(@Valid @RequestBody AiSubscriptionFeeBatchRequest request) {
        return ResponseEntity.ok(ingestion.ingest(request));
    }
    @GetMapping("/sources")
    public List<AiSourceStatusView> sources() { return ingestion.statuses(); }
    @GetMapping("/pricing-snapshots")
    public List<AiPricingSnapshot> pricingSnapshots() { return ingestion.pricingSnapshots(); }
}
