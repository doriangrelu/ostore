-- Filtre de la liste des transactions par référence client (ADR-0017 §5).
CREATE INDEX IX_OST_TRANSACTION_REFERENCE ON OST_TRANSACTION (CLIENT_REFERENCE) ${ostore_index_tablespace_clause};
