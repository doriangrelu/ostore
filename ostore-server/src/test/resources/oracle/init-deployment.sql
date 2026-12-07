-- Déploiement Oracle à deux comptes (TI OracleDeploymentIT, ADR-0005), à exécuter en compte privilégié (SYSTEM) dans
-- la PDB. Les tablespaces sont créés une fois ; les comptes, supprimés avant par le TI, sont recréés à chaque scénario.

-- Tablespaces dédiés : tables d'un côté, index de l'autre.
CREATE TABLESPACE IF NOT EXISTS OSTORE_DATA DATAFILE 'ostore_data01.dbf' SIZE 20M AUTOEXTEND ON NEXT 10M;

CREATE TABLESPACE IF NOT EXISTS OSTORE_IDX DATAFILE 'ostore_idx01.dbf' SIZE 20M AUTOEXTEND ON NEXT 10M;

-- Propriétaire du schéma : crée les tables (et la séquence des colonnes d'identité), les droits et les synonymes.
-- Son tablespace par défaut (USERS) ne reçoit que la table d'historique de Flyway : un objet OStore qui y tomberait
-- aurait perdu sa clause de tablespace.
CREATE USER OSTORE_OWNER IDENTIFIED BY "ostore_owner"
    DEFAULT TABLESPACE USERS
    QUOTA UNLIMITED ON USERS
    QUOTA UNLIMITED ON OSTORE_DATA
    QUOTA UNLIMITED ON OSTORE_IDX;

GRANT CREATE SESSION, CREATE TABLE, CREATE SEQUENCE, CREATE ANY SYNONYM, CREATE PUBLIC SYNONYM, DROP PUBLIC SYNONYM
    TO OSTORE_OWNER;

-- Compte applicatif : connexion seulement ; il lit et écrit les tables du propriétaire par les droits que celui-ci
-- lui donne (R__ostore_grants.sql).
CREATE USER OSTORE_APP IDENTIFIED BY "ostore_app";

GRANT CREATE SESSION TO OSTORE_APP;
