COMMENT ON TABLE OST_UPLOAD IS 'Envois en plusieurs parties (ADR-0010). Pas de clé étrangère vers le bucket, l''objet ou la transaction : un envoi clos reste en historique quand l''objet ou le bucket sont supprimés.';

COMMENT ON COLUMN OST_UPLOAD.ID IS 'Identifiant de l''envoi (UUID v7).';

COMMENT ON COLUMN OST_UPLOAD.BUCKET_ID IS 'Bucket de l''objet visé.';

COMMENT ON COLUMN OST_UPLOAD.OBJECT_ID IS 'Objet visé, enregistré en attente dès le démarrage de l''envoi.';

COMMENT ON COLUMN OST_UPLOAD.REPLACES IS '1 si l''envoi remplace le contenu d''un objet existant, 0 s''il crée un objet.';

COMMENT ON COLUMN OST_UPLOAD.TRANSACTION_ID IS 'Transaction de l''envoi : interne, implicite ou rejointe (ADR-0016).';

COMMENT ON COLUMN OST_UPLOAD.AUTO_COMMIT IS '1 si la finalisation valide elle-même la transaction (envoi sans en-tête transactionnel).';

COMMENT ON COLUMN OST_UPLOAD.STATUS IS 'OPEN, COMPLETED ou ABORTED.';

COMMENT ON COLUMN OST_UPLOAD.CREATED_AT IS 'Date (UTC) de démarrage de l''envoi.';

COMMENT ON COLUMN OST_UPLOAD.VERSION IS 'Version pour le verrouillage optimiste.';

COMMENT ON TABLE OST_UPLOAD_PART IS 'Parties reçues d''un envoi ouvert : un blob ordinaire chacune, retirées à la clôture de l''envoi.';

COMMENT ON COLUMN OST_UPLOAD_PART.UPLOAD_ID IS 'Envoi de la partie.';

COMMENT ON COLUMN OST_UPLOAD_PART.PART_NUMBER IS 'Numéro de la partie (1 à 10000) ; un numéro renvoyé remplace la partie.';

COMMENT ON COLUMN OST_UPLOAD_PART.DRIVER_ID IS 'Instance de driver stockant le blob de la partie.';

COMMENT ON COLUMN OST_UPLOAD_PART.BLOB_PATH IS 'Chemin du blob de la partie sous la racine du driver.';

COMMENT ON COLUMN OST_UPLOAD_PART.SIZE_BYTES IS 'Taille de la partie en octets.';

COMMENT ON COLUMN OST_UPLOAD_PART.MD5 IS 'Empreinte MD5 hexadécimale de la partie (son ETag).';

COMMENT ON COLUMN OST_UPLOAD_PART.CREATED_AT IS 'Date (UTC) de réception de la partie.';
