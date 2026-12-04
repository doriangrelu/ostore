CREATE UNIQUE INDEX PK_OST_UPLOAD ON OST_UPLOAD (ID) ${ostore_index_tablespace_clause};

-- Envois ouverts d'une transaction (validation refusée, annulation et expiration qui les abandonnent).
CREATE INDEX IX_OST_UPLOAD_TRANSACTION ON OST_UPLOAD (TRANSACTION_ID, STATUS) ${ostore_index_tablespace_clause};

-- Envoi ouvert d'un objet (contenu refusé tant qu'il est en cours).
CREATE INDEX IX_OST_UPLOAD_OBJECT ON OST_UPLOAD (OBJECT_ID, STATUS) ${ostore_index_tablespace_clause};

-- Colonne de tête = FK UPLOAD_ID.
CREATE UNIQUE INDEX PK_OST_UPLOAD_PART ON OST_UPLOAD_PART (UPLOAD_ID, PART_NUMBER) ${ostore_index_tablespace_clause};
