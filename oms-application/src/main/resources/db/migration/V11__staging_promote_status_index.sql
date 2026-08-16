-- Support staging → Order promotion polling for bulk JDBC import (Feature B).

CREATE INDEX IF NOT EXISTS idx_order_import_row_status
    ON staging.order_import_row (validation_status, batch_id)
    WHERE validation_status = 'STAGED';
