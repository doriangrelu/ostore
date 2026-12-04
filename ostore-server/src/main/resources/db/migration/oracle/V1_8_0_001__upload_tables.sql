-- Envois en plusieurs parties (ADR-0010) : l'objet visé est enregistré en attente dès le démarrage, les parties
-- sont des blobs ordinaires, assemblés en un seul blob à la finalisation.
CREATE TABLE OST_UPLOAD (
    ID              RAW(16)                  NOT NULL,
    BUCKET_ID       RAW(16)                  NOT NULL,
    OBJECT_ID       RAW(16)                  NOT NULL,
    REPLACES        NUMBER(1)                NOT NULL,
    TRANSACTION_ID  RAW(16)                  NOT NULL,
    AUTO_COMMIT     NUMBER(1)                NOT NULL,
    STATUS          VARCHAR2(16 CHAR)        NOT NULL,
    CREATED_AT      TIMESTAMP WITH TIME ZONE NOT NULL,
    VERSION         NUMBER(19)               NOT NULL
) ${ostore_table_tablespace_clause};

-- Parties reçues d'un envoi ouvert ; retirées à sa clôture, leurs blobs purgés.
CREATE TABLE OST_UPLOAD_PART (
    UPLOAD_ID    RAW(16)                  NOT NULL,
    PART_NUMBER  NUMBER(10)               NOT NULL,
    DRIVER_ID    VARCHAR2(64 CHAR)        NOT NULL,
    BLOB_PATH    VARCHAR2(512 CHAR)       NOT NULL,
    SIZE_BYTES   NUMBER(19)               NOT NULL,
    MD5          VARCHAR2(32 CHAR)        NOT NULL,
    CREATED_AT   TIMESTAMP WITH TIME ZONE NOT NULL
) ${ostore_table_tablespace_clause};
