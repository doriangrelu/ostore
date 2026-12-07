# ADR-0005 — Migrations Flyway PostgreSQL / Oracle

- Statut : **Accepté** (validé par l'utilisateur, 2026-09-25) ; révisé le 2026-12-07 (jalon M7 : schéma appliqué
  à part, validé au démarrage)

## Décision
- **Flyway** (OSS, module `flyway-database-oracle`), scripts **SQL natifs** — lisibles par tous.
- Un répertoire par SGBD, **même numérotation** des deux côtés :
  `db/migration/{postgresql,oracle}/V<version>_<seq>__<description>.sql`.
- Une migration « logique » = plusieurs fichiers séparés, dans cet ordre :
  `001__tables` → `002__indexes` → `003__primary_unique_keys` → `004__foreign_keys` → `005__comments`.
- **Oracle** — placeholders contenant la clause **complète** (vide par défaut, donc optionnelle) :
  - `${ostore_table_tablespace_clause}` → ex. `TABLESPACE OSTORE_DATA`
  - `${ostore_index_tablespace_clause}` → ex. `TABLESPACE OSTORE_IDX`
  - Les PK/UK sont créées **après** leur index explicite (`USING INDEX <idx>`) pour que l'index
    atterrisse dans le tablespace d'index.
- **Synonymes / grants** : location Flyway séparée et **optionnelle**
  (`db/optional/oracle/synonyms`, `.../grants`), scripts répétables `R__`, paramétrés par
  `${ostore_schema_owner}`, `${ostore_app_user}`, `${ostore_synonym_type}` (`PRIVATE`/`PUBLIC`).
  Cas couverts : schéma propriétaire ≠ utilisateur applicatif ; pas de synonyme (accès qualifié).
- **Exécution** : soit par l'application au démarrage (`ostore.database.migrate=true`, défaut), soit appliquées à
  part via l'outil de rendu SQL, Flyway OSS n'offrant pas de *dry-run*.
  - `ostore.database.migrate=false` : l'application ne migre jamais ; Flyway **valide** le schéma au démarrage,
    migrations en attente comprises, sans rien créer (pas même la table d'historique sur une base vide). Schéma en
    retard, vide ou divergent (somme de contrôle) : l'application refuse de démarrer, en donnant la version attendue
    (dernière migration embarquée), la version trouvée, les scripts en attente ou divergents et le diagnostic de
    Flyway. Un schéma plus récent que l'application est toléré, comme en migration au démarrage (retour arrière du
    jar, montée de version progressive) : les motifs `spring.flyway.ignore-migration-patterns` (défaut de Flyway
    `*:future`) s'appliquent.
  - Compte de migration distinct du compte applicatif : `spring.flyway.user` / `spring.flyway.password` (Spring
    Boot) ; le compte applicatif est celui de la source de données. Sans `spring.flyway.user`, la validation lit
    l'historique avec le compte applicatif (grant et synonyme sur la table d'historique).

Détails de style : [conventions/database.md](../conventions/database.md).
