package com.cloudcost.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record BudgetRequest(
    @NotBlank @Size(max=120) String name,
    @NotNull @DecimalMin("0.01") @Digits(integer=16, fraction=2) BigDecimal monthlyLimit,
    @NotBlank @Pattern(regexp="[A-Za-z]{3}", message="must be a three-letter currency code") String currency
) {}
