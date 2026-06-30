package com.company.oms.integration.imports.api.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record BuyerRequestDto(
        @NotBlank @Size(max = 256) String name,
        @Size(max = 32) String phone,
        @Email @Size(max = 256) String email
) {
}
