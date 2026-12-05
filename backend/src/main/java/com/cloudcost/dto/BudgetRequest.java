package com.cloudcost.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record BudgetRequest(
    @NotBlank String name,
    @NotNull @DecimalMin("0.01") BigDecimal monthlyLimit,
    @NotBlank @Size(max=8) String currency
) {}
