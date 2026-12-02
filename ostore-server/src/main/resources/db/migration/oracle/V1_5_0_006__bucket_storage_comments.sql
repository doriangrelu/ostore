COMMENT ON COLUMN OST_BUCKET.STORAGE_LAYOUT IS 'Stratégie de chemins des nouveaux blobs du bucket (date, hashed, flat…) ; vide : celle de son instance de driver (ADR-0019).';
COMMENT ON COLUMN OST_BUCKET.STORAGE_LOCATION IS 'Emplacement relatif des nouveaux blobs dans l''instance de driver : sous-dossier sous la racine, préfixe sous le préfixe S3 ; vide : à la racine (ADR-0019).';
COMMENT ON COLUMN OST_BUCKET.STORAGE_REVISION IS 'Révision des réglages de stockage, incrémentée à chaque changement (ADR-0019 §2).';
