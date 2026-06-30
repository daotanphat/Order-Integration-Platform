package com.company.oms.integration.imports.api.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Size;

public record PaymentRequestDto(
        @Size(max = 64) String method,
        @DecimalMin("0.0") String paidAmount
) {
}
