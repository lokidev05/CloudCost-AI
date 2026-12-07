package com.cloudcost.aiusage;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AiCostObservationInput(
    @NotNull Instant observedAt,
    @NotBlank @Pattern(regexp="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}") String observationId,
    @NotNull AiCostKind kind,
    UUID usageEventId,
    @NotNull @DecimalMin("0") @Digits(integer=14,fraction=10) BigDecimal amount,
    @NotNull @Pattern(regexp="[A-Za-z]{3}") String currency,
    UUID pricingSnapshotId
) {}
