-- Intention de purge d'un blob, annulée ou avancée par son emplacement (ADR-0006, révision du 2026-11-30).
CREATE INDEX IX_OST_BLOB_PURGE_BLOB ON OST_BLOB_PURGE (DRIVER_ID, BLOB_PATH) ${ostore_index_tablespace_clause};
