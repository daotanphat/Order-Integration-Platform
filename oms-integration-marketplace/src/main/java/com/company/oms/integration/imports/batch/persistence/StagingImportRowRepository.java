package com.company.oms.integration.imports.batch.persistence;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class StagingImportRowRepository {

    private static final String SELECT_STAGED = """
            SELECT batch_id, row_num, raw_data::text, validation_status, error_message
            FROM staging.order_import_row
            WHERE validation_status = 'STAGED'
            ORDER BY batch_id, row_num
            LIMIT ?
            """;

    private static final String UPDATE_STATUS = """
            UPDATE staging.order_import_row
            SET validation_status = ?, error_message = ?
            WHERE batch_id = ? AND row_num = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public StagingImportRowRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<StagingImportRow> findStaged(int limit) {
        return jdbcTemplate.query(
                SELECT_STAGED,
                (rs, rowNum) -> new StagingImportRow(
                        (UUID) rs.getObject("batch_id"),
                        rs.getInt("row_num"),
                        rs.getString("raw_data"),
                        rs.getString("validation_status"),
                        rs.getString("error_message")),
                limit);
    }

    public void markPromoted(UUID batchId, int rowNum) {
        jdbcTemplate.update(UPDATE_STATUS, "PROMOTED", null, batchId, rowNum);
    }

    public void markPromoteFailed(UUID batchId, int rowNum, String errorMessage) {
        String truncated = errorMessage == null
                ? "promote failed"
                : errorMessage.substring(0, Math.min(errorMessage.length(), 1000));
        jdbcTemplate.update(UPDATE_STATUS, "PROMOTE_FAILED", truncated, batchId, rowNum);
    }
}
