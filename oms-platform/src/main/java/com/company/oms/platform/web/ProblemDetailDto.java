package com.company.oms.platform.web;

import java.util.List;

public record ProblemDetailDto(
        String code,
        String message,
        String correlationId,
        List<FieldErrorDto> fields
) {
}
