COMMENT ON COLUMN OST_OBJECT.STORAGE_REVISION IS 'Révision des réglages de stockage du bucket sous laquelle le blob a été écrit : une révision antérieure à celle du bucket signale un blob à l''ancien emplacement (ADR-0019).';

COMMENT ON TABLE OST_BLOB_MIGRATION IS 'File des objets dont le blob est à déplacer vers les réglages de stockage actuels de leur bucket (ADR-0019 §3). Pas de clé étrangère : un objet supprimé ou remplacé entre-temps est simplement retiré de la file.';
COMMENT ON COLUMN OST_BLOB_MIGRATION.OBJECT_ID IS 'Objet à déplacer (identifiant public, jamais une ligne de remplacement en attente).';
COMMENT ON COLUMN OST_BLOB_MIGRATION.BUCKET_ID IS 'Bucket de l''objet, pour suivre et arrêter la migration d''un bucket.';
COMMENT ON COLUMN OST_BLOB_MIGRATION.NOT_BEFORE IS 'Date (UTC) à partir de laquelle le job peut traiter la ligne ; repoussée pendant un traitement (bail), après un échec ou tant que l''objet est en attente.';
COMMENT ON COLUMN OST_BLOB_MIGRATION.ATTEMPTS IS 'Nombre d''échecs ; au-delà du maximum configuré, la ligne n''est plus traitée et compte comme échec.';
COMMENT ON COLUMN OST_BLOB_MIGRATION.LAST_ERROR IS 'Message du dernier échec, tronqué.';
COMMENT ON COLUMN OST_BLOB_MIGRATION.CREATED_AT IS 'Date (UTC) de mise en file.';

COMMENT ON TABLE OST_BUCKET_MIGRATION IS 'Dernier changement de réglages de stockage de chaque bucket et progression de sa migration (ADR-0019 §3).';
COMMENT ON COLUMN OST_BUCKET_MIGRATION.BUCKET_ID IS 'Bucket concerné ; ligne retirée avec le bucket.';
COMMENT ON COLUMN OST_BUCKET_MIGRATION.MIGRATION_MODE IS 'Mode choisi au dernier changement : NEW_BLOBS_ONLY, FULL ou ON_ACCESS.';
COMMENT ON COLUMN OST_BUCKET_MIGRATION.STORAGE_REVISION IS 'Révision de stockage du bucket visée par ce changement.';
COMMENT ON COLUMN OST_BUCKET_MIGRATION.MOVED_COUNT IS 'Nombre de blobs déplacés depuis ce changement.';
COMMENT ON COLUMN OST_BUCKET_MIGRATION.STARTED_AT IS 'Date (UTC) du changement.';
COMMENT ON COLUMN OST_BUCKET_MIGRATION.FINISHED_AT IS 'Date (UTC) à laquelle la file du bucket s''est vidée ; vide tant qu''il reste des blobs à déplacer.';
