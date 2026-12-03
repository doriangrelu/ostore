-- Révision de stockage sous laquelle le blob de chaque objet a été écrit (ADR-0019 §2).
ALTER TABLE OST_OBJECT ADD COLUMN STORAGE_REVISION BIGINT DEFAULT 0 NOT NULL;

-- File des objets dont le blob est à déplacer vers les réglages de stockage actuels de leur bucket (ADR-0019 §3).
CREATE TABLE OST_BLOB_MIGRATION (
    OBJECT_ID   UUID                     NOT NULL,
    BUCKET_ID   UUID                     NOT NULL,
    NOT_BEFORE  TIMESTAMP WITH TIME ZONE NOT NULL,
    ATTEMPTS    INTEGER                  NOT NULL,
    LAST_ERROR  VARCHAR(1000),
    CREATED_AT  TIMESTAMP WITH TIME ZONE NOT NULL
);

-- Dernier changement de réglages de stockage de chaque bucket et progression de sa migration.
CREATE TABLE OST_BUCKET_MIGRATION (
    BUCKET_ID         UUID                     NOT NULL,
    MIGRATION_MODE    VARCHAR(32)              NOT NULL,
    STORAGE_REVISION  BIGINT                   NOT NULL,
    MOVED_COUNT       BIGINT                   NOT NULL,
    STARTED_AT        TIMESTAMP WITH TIME ZONE NOT NULL,
    FINISHED_AT       TIMESTAMP WITH TIME ZONE
);
