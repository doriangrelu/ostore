-- Objets d'un bucket écrits sous une révision antérieure : mise en file d'une migration complète.
CREATE INDEX IX_OST_OBJECT_BUCKET_REVISION ON OST_OBJECT (BUCKET_ID, STORAGE_REVISION) ${ostore_index_tablespace_clause};

CREATE UNIQUE INDEX PK_OST_BLOB_MIGRATION ON OST_BLOB_MIGRATION (OBJECT_ID) ${ostore_index_tablespace_clause};

-- Sélection des lignes échues par le job de migration.
CREATE INDEX IX_OST_BLOB_MIGR_NOT_BEFORE ON OST_BLOB_MIGRATION (NOT_BEFORE) ${ostore_index_tablespace_clause};

-- Comptage et retrait des lignes d'un bucket (suivi, arrêt d'une migration).
CREATE INDEX IX_OST_BLOB_MIGRATION_BUCKET ON OST_BLOB_MIGRATION (BUCKET_ID) ${ostore_index_tablespace_clause};

CREATE UNIQUE INDEX PK_OST_BUCKET_MIGRATION ON OST_BUCKET_MIGRATION (BUCKET_ID) ${ostore_index_tablespace_clause};
