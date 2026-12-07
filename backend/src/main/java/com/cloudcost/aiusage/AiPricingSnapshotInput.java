package com.cloudcost.aiusage;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AiPricingSnapshotInput(
    @NotNull UUID snapshotId,
    @NotBlank @Size(max=160) @Pattern(regexp="[A-Za-z0-9._:/-]+") String modelId,
    @NotBlank @Size(max=64) @Pattern(regexp="[A-Za-z][A-Za-z0-9_-]*") String tokenCategory,
    @NotNull @DecimalMin("0") @Digits(integer=14,fraction=10) BigDecimal unitPrice,
    @NotBlank @Size(max=32) @Pattern(regexp="[A-Za-z0-9_-]+") String pricingUnit,
    @NotBlank @Pattern(regexp="[A-Za-z]{3}") String currency,
    @NotNull Instant effectiveFrom,
    Instant effectiveTo,
    @NotBlank @Size(max=200) @Pattern(regexp="[A-Za-z0-9._:/-]+") String sourceReference,
    @NotNull Instant observedAt
) {
    @AssertTrue(message="effectiveTo must follow effectiveFrom when provided.")
    public boolean effectivePeriodValid(){return effectiveTo==null || effectiveFrom==null || effectiveTo.isAfter(effectiveFrom);}
}
