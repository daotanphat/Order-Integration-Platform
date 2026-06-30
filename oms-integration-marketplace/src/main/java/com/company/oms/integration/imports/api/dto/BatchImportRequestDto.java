package com.company.oms.integration.imports.api.dto;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

public record BatchImportRequestDto(
        @NotEmpty @Size(max = 1000) List<@Valid ImportOrderRequestDto> orders
) {
}
