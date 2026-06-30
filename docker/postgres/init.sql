-- PostgreSQL bootstrap for local Docker Compose.
-- Application Flyway migrations manage bounded-context schemas.

GRANT ALL PRIVILEGES ON DATABASE oms_db TO oms_app;

ALTER DATABASE oms_db SET search_path TO public;
