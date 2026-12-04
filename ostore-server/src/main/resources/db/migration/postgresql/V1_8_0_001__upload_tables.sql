-- Envois en plusieurs parties (ADR-0010) : l'objet visé est enregistré en attente dès le démarrage, les parties
-- sont des blobs ordinaires, assemblés en un seul blob à la finalisation.
CREATE TABLE OST_UPLOAD (
    ID              UUID                     NOT NULL,
    BUCKET_ID       UUID                     NOT NULL,
    OBJECT_ID       UUID                     NOT NULL,
    REPLACES        SMALLINT                 NOT NULL,
    TRANSACTION_ID  UUID                     NOT NULL,
    AUTO_COMMIT     SMALLINT                 NOT NULL,
    STATUS          VARCHAR(16)              NOT NULL,
    CREATED_AT      TIMESTAMP WITH TIME ZONE NOT NULL,
    VERSION         BIGINT                   NOT NULL
);

-- Parties reçues d'un envoi ouvert ; retirées à sa clôture, leurs blobs purgés.
CREATE TABLE OST_UPLOAD_PART (
    UPLOAD_ID    UUID                     NOT NULL,
    PART_NUMBER  INTEGER                  NOT NULL,
    DRIVER_ID    VARCHAR(64)              NOT NULL,
    BLOB_PATH    VARCHAR(512)             NOT NULL,
    SIZE_BYTES   BIGINT                   NOT NULL,
    MD5          VARCHAR(32)              NOT NULL,
    CREATED_AT   TIMESTAMP WITH TIME ZONE NOT NULL
);
