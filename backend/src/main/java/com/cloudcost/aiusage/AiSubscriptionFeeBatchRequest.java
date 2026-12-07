package com.cloudcost.aiusage;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record AiSubscriptionFeeBatchRequest(
    @NotBlank @Size(max=64) @Pattern(regexp="[a-z][a-z0-9_-]*") String providerId,
    @NotBlank @Size(max=80) @Pattern(regexp="[a-z][a-z0-9_-]*") String sourceId,
    @NotEmpty @Size(max=500) List<@Valid AiSubscriptionFeeObservationInput> observations
) {}
