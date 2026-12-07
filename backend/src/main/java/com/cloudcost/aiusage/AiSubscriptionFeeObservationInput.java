package com.cloudcost.aiusage;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public record AiSubscriptionFeeObservationInput(
    @NotNull Instant observedAt,
    @NotBlank @Pattern(regexp="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}") String observationId,
    @NotBlank @Size(max=120) @Pattern(regexp="[A-Za-z0-9._:-]+") String planId,
    @NotBlank @Size(max=160) String planName,
    @NotBlank @Size(max=32) @Pattern(regexp="[A-Za-z0-9_-]+") String billingPeriod,
    @NotNull @DecimalMin("0") @Digits(integer=14,fraction=10) BigDecimal amount,
    @NotNull @Pattern(regexp="[A-Za-z]{3}") String currency,
    Instant periodStartedAt,
    Instant periodEndsAt,
    @NotNull AiObservationProvenance provenance
) {}
