-- Révision de stockage sous laquelle le blob de chaque objet a été écrit (ADR-0019 §2).
ALTER TABLE OST_OBJECT ADD (STORAGE_REVISION NUMBER(19) DEFAULT 0 NOT NULL);

-- File des objets dont le blob est à déplacer vers les réglages de stockage actuels de leur bucket (ADR-0019 §3).
CREATE TABLE OST_BLOB_MIGRATION (
    OBJECT_ID   RAW(16)                  NOT NULL,
    BUCKET_ID   RAW(16)                  NOT NULL,
    NOT_BEFORE  TIMESTAMP WITH TIME ZONE NOT NULL,
    ATTEMPTS    NUMBER(10)               NOT NULL,
    LAST_ERROR  VARCHAR2(1000 CHAR),
    CREATED_AT  TIMESTAMP WITH TIME ZONE NOT NULL
) ${ostore_table_tablespace_clause};

-- Dernier changement de réglages de stockage de chaque bucket et progression de sa migration.
CREATE TABLE OST_BUCKET_MIGRATION (
    BUCKET_ID         RAW(16)                  NOT NULL,
    MIGRATION_MODE    VARCHAR2(32 CHAR)        NOT NULL,
    STORAGE_REVISION  NUMBER(19)               NOT NULL,
    MOVED_COUNT       NUMBER(19)               NOT NULL,
    STARTED_AT        TIMESTAMP WITH TIME ZONE NOT NULL,
    FINISHED_AT       TIMESTAMP WITH TIME ZONE
) ${ostore_table_tablespace_clause};
