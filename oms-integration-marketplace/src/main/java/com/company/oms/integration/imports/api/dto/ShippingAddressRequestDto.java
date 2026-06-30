package com.company.oms.integration.imports.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ShippingAddressRequestDto(
        @NotBlank @Size(max = 256) String line1,
        @Size(max = 256) String line2,
        @Size(max = 128) String city,
        @Size(max = 32) String postalCode,
        @NotBlank @Size(min = 2, max = 2) String country
) {
}
