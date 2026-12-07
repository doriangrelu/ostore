-- Droits du compte applicatif sur le schéma du propriétaire (ADR-0005), exécutés par le propriétaire.
-- Location optionnelle, ajoutée par ostore.database.oracle.grants=true. Chaque table OStore y figure : une nouvelle
-- table s'ajoute ici et dans R__ostore_synonyms.sql (skill db-migration).

GRANT SELECT, INSERT, UPDATE, DELETE ON OST_BUCKET TO ${ostore_app_user};

GRANT SELECT, INSERT, UPDATE, DELETE ON OST_OBJECT TO ${ostore_app_user};

GRANT SELECT, INSERT, UPDATE, DELETE ON OST_OBJECT_METADATA TO ${ostore_app_user};

GRANT SELECT, INSERT, UPDATE, DELETE ON OST_BLOB_PURGE TO ${ostore_app_user};

GRANT SELECT, INSERT, UPDATE, DELETE ON OST_TRANSACTION TO ${ostore_app_user};

GRANT SELECT, INSERT, UPDATE, DELETE ON OST_BLOB_MIGRATION TO ${ostore_app_user};

GRANT SELECT, INSERT, UPDATE, DELETE ON OST_BUCKET_MIGRATION TO ${ostore_app_user};

GRANT SELECT, INSERT, UPDATE, DELETE ON OST_UPLOAD TO ${ostore_app_user};

GRANT SELECT, INSERT, UPDATE, DELETE ON OST_UPLOAD_PART TO ${ostore_app_user};

-- Table d'historique de Flyway : lecture seule, pour la validation du schéma au démarrage (ostore.database.migrate=false).
GRANT SELECT ON OST_SCHEMA_HISTORY TO ${ostore_app_user};
