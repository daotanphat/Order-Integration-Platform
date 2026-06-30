package com.company.oms.integration.imports.application;

import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.integration.imports.domain.model.ImportJob;

public interface ImportMessagePublisher {

    void publishImportOrder(ImportJob job, ImportOrderRequestDto request);
}
