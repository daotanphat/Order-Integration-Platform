package com.company.oms.integration.imports.api.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record ImportOrderLineRequestDto(
        @NotBlank @Size(max = 64) String skuCode,
        @NotNull @Positive Integer quantity,
        @NotNull @DecimalMin("0.0") String unitPrice,
        @Size(max = 128) String channelLineId
) {
}
