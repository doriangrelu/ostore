-- Synonymes des tables du propriétaire (ADR-0005), créés par le propriétaire : l'application, connectée avec le compte
-- applicatif, les nomme sans préfixe de schéma. Location optionnelle, ajoutée par ostore.database.oracle.synonyms=true.
-- Synonymes privés (défaut) : dans le schéma du compte applicatif, ${ostore_synonym_type} vide et
-- ${ostore_synonym_prefix} = <compte applicatif>. ; publics : ${ostore_synonym_type} = PUBLIC, ${ostore_synonym_prefix} vide.
-- Chaque table OStore y figure : une nouvelle table s'ajoute ici et dans R__ostore_grants.sql (skill db-migration).

CREATE OR REPLACE ${ostore_synonym_type} SYNONYM ${ostore_synonym_prefix}OST_BUCKET FOR ${ostore_schema_owner}.OST_BUCKET;

CREATE OR REPLACE ${ostore_synonym_type} SYNONYM ${ostore_synonym_prefix}OST_OBJECT FOR ${ostore_schema_owner}.OST_OBJECT;

CREATE OR REPLACE ${ostore_synonym_type} SYNONYM ${ostore_synonym_prefix}OST_OBJECT_METADATA FOR ${ostore_schema_owner}.OST_OBJECT_METADATA;

CREATE OR REPLACE ${ostore_synonym_type} SYNONYM ${ostore_synonym_prefix}OST_BLOB_PURGE FOR ${ostore_schema_owner}.OST_BLOB_PURGE;

CREATE OR REPLACE ${ostore_synonym_type} SYNONYM ${ostore_synonym_prefix}OST_TRANSACTION FOR ${ostore_schema_owner}.OST_TRANSACTION;

CREATE OR REPLACE ${ostore_synonym_type} SYNONYM ${ostore_synonym_prefix}OST_BLOB_MIGRATION FOR ${ostore_schema_owner}.OST_BLOB_MIGRATION;

CREATE OR REPLACE ${ostore_synonym_type} SYNONYM ${ostore_synonym_prefix}OST_BUCKET_MIGRATION FOR ${ostore_schema_owner}.OST_BUCKET_MIGRATION;

CREATE OR REPLACE ${ostore_synonym_type} SYNONYM ${ostore_synonym_prefix}OST_UPLOAD FOR ${ostore_schema_owner}.OST_UPLOAD;

CREATE OR REPLACE ${ostore_synonym_type} SYNONYM ${ostore_synonym_prefix}OST_UPLOAD_PART FOR ${ostore_schema_owner}.OST_UPLOAD_PART;

CREATE OR REPLACE ${ostore_synonym_type} SYNONYM ${ostore_synonym_prefix}OST_SCHEMA_HISTORY FOR ${ostore_schema_owner}.OST_SCHEMA_HISTORY;
