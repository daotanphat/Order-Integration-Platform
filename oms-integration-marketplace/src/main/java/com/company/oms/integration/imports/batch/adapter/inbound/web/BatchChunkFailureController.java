package com.company.oms.integration.imports.batch.adapter.inbound.web;

import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.company.oms.integration.imports.batch.failure.DataFailureCsvExporter;

@RestController
@RequestMapping("/internal/batch-jobs")
public class BatchChunkFailureController {

    private final DataFailureCsvExporter csvExporter;

    public BatchChunkFailureController(DataFailureCsvExporter csvExporter) {
        this.csvExporter = csvExporter;
    }

    @GetMapping(value = "/{importJobId}/failures/export.csv", produces = "text/csv")
    public ResponseEntity<String> exportDataFailures(@PathVariable UUID importJobId) {
        String csv = csvExporter.exportCsv(importJobId);
        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"batch-data-failures-" + importJobId + ".csv\"")
                .contentType(new MediaType("text", "csv"))
                .body(csv);
    }
}
