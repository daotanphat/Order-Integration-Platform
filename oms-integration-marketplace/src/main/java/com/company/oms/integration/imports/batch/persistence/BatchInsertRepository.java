package com.company.oms.integration.imports.batch.persistence;

import com.company.oms.integration.imports.batch.model.BatchChunk;
import com.company.oms.integration.imports.batch.model.BatchImportOrderItem;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * JDBC batch insert into {@code staging.order_import_row}.
 */
@Repository
public class BatchInsertRepository {

    private static final String INSERT_SQL = """
            INSERT INTO staging.order_import_row (
                batch_id,
                row_num,
                raw_data,
                validation_status,
                error_message
            ) VALUES (?, ?, ?::jsonb, ?, ?)
            """;

    private final JdbcTemplate jdbcTemplate;

    public BatchInsertRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public int insertChunk(BatchChunk chunk) {
        if (chunk.items().isEmpty()) {
            return 0;
        }

        jdbcTemplate.batchUpdate(
                INSERT_SQL,
                chunk.items(),
                chunk.size(),
                (statement, item) -> bindRow(statement, chunk.importJobId(), item));

        return chunk.size();
    }

    private static void bindRow(
            java.sql.PreparedStatement statement,
            java.util.UUID importJobId,
            BatchImportOrderItem item) throws java.sql.SQLException {
        statement.setObject(1, importJobId);
        statement.setInt(2, item.rowNum());
        statement.setString(3, item.rawPayloadJson());
        statement.setString(4, "STAGED");
        statement.setString(5, null);
    }
}
