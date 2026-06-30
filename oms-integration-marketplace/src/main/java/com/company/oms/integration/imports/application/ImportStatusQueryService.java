package com.company.oms.integration.imports.application;

import java.util.UUID;

import com.company.oms.integration.imports.api.dto.BatchImportStatusResponseDto;
import com.company.oms.integration.imports.api.dto.ImportStatusResponseDto;

public interface ImportStatusQueryService {

    ImportStatusResponseDto getImportStatus(UUID importId);

    BatchImportStatusResponseDto getBatchStatus(UUID batchId);
}
