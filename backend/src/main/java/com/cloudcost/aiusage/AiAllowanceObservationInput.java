package com.cloudcost.aiusage;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public record AiAllowanceObservationInput(
    @NotNull Instant observedAt,
    @NotBlank @Pattern(regexp="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}") String observationId,
    @NotBlank @Size(max=64) @Pattern(regexp="[a-z][a-z0-9_-]*") String windowKind,
    @NotBlank @Size(max=32) @Pattern(regexp="[a-zA-Z0-9_-]+") String unit,
    @DecimalMin("0") @Digits(integer=18,fraction=6) BigDecimal limitValue,
    @DecimalMin("0") @Digits(integer=18,fraction=6) BigDecimal usedValue,
    Instant windowStartedAt,
    Instant resetsAt,
    @NotNull AiObservationProvenance provenance
) {
    @AssertTrue(message="At least one of limitValue or usedValue is required.")
    public boolean hasAllowanceValue() { return limitValue != null || usedValue != null; }
    @AssertTrue(message="resetsAt must be later than observedAt when provided.")
    public boolean resetIsInFutureAtObservation() { return resetsAt == null || observedAt == null || resetsAt.isAfter(observedAt); }
}
