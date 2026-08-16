package com.company.oms.integration.imports.api.dto;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

/**
 * Bulk JDBC import body. Size bounds are soft at bean-validation level;
 * {@code BulkImportAcceptanceService} enforces {@code oms.batch-import} min/max.
 */
public record BulkImportRequestDto(
        @NotEmpty @Size(max = 20000) List<@Valid ImportOrderRequestDto> orders
) {
}
