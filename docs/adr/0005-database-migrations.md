# ADR-0005 — Migrations Flyway PostgreSQL / Oracle

- Statut : **Accepté** (validé par l'utilisateur, 2026-09-25) ; révisé le 2026-12-07 (jalon M7 : schéma appliqué
  à part, validé au démarrage ; déploiement Oracle à deux comptes)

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
  (`db/optional/oracle/synonyms`, `.../grants`), scripts répétables `R__`, ajoutés par
  `ostore.database.oracle.synonyms=true` et `ostore.database.oracle.grants=true` (Oracle seulement : refus de démarrer
  sur PostgreSQL), qui exigent `ostore.database.oracle.schema-owner` et `ostore.database.oracle.app-user` (identifiants
  SQL validés). Placeholders `${ostore_schema_owner}`, `${ostore_app_user}`, `${ostore_synonym_type}` et
  `${ostore_synonym_prefix}`, calculés depuis `ostore.database.oracle.synonym-type` (`PRIVATE` par défaut, `PUBLIC`) :
  un script ne pouvant pas choisir sa syntaxe, `${ostore_synonym_type}` vaut le mot-clé SQL (`PUBLIC`, vide pour un
  synonyme privé) et `${ostore_synonym_prefix}` le schéma du synonyme privé (`<compte applicatif>.`, vide en public).
  Les grants donnent lecture et écriture de chaque table `OST_*` et la seule lecture de la table d'historique ; chaque
  table y est listée (pas de PL/SQL), et une nouvelle table s'ajoute aux deux scripts.
  Cas couverts (TI `DeploymentOracleIT`) : propriétaire ≠ compte applicatif, synonymes privés, publics, ou aucun
  synonyme avec `spring.datasource.hikari.connection-init-sql=ALTER SESSION SET CURRENT_SCHEMA=<propriétaire>`.
- **Exécution** : soit par l'application au démarrage (`ostore.database.migrate=true`, défaut), soit appliquées à
  part via l'outil de rendu SQL, Flyway OSS n'offrant pas de *dry-run*.
  - **Rendu hors ligne** : commande du jar `render-sql` (`java -jar ostore-server.jar render-sql --vendor
    oracle|postgresql [--from <version>] [--to <version>] …`), détectée dans `main` avant Spring : ni contexte, ni
    serveur, ni connexion. Elle lit les scripts embarqués (et les répétables des droits et synonymes demandés), dans
    l'ordre de Flyway, versions strictement postérieures à `--from` et jusqu'à `--to` ; résout les placeholders par le
    lecteur de Flyway avec ceux de `DatabaseProperties` (mêmes validations que l'application). Sans `--from`, la table
    d'historique en tête, dans la forme que Flyway lui donne. Après chaque script, sa **ligne d'historique** : version,
    description, type `SQL`, script et **somme de contrôle de Flyway** (classe interne `ChecksumCalculator`, faute
    d'API publique hors base : CRC32 du texte brut pour un versionné, du texte aux placeholders résolus pour un
    répétable, comme Flyway 12), rang `MAX + 1`, utilisateur de la session, durée nulle ; pour un répétable, la ligne
    remplace celle du même script. Preuve de non-divergence : TI `RenderedSqlPostgresIT` et `RenderedSqlOracleIT`
    (même schéma et même historique qu'une base migrée par Flyway, en complet et en incrémental, puis démarrage en
    validation et aucune migration rejouée), et test unitaire qui compare les sommes au résolveur de Flyway.
  - `ostore.database.migrate=false` : l'application ne migre jamais ; Flyway **valide** le schéma au démarrage,
    migrations en attente comprises, sans rien créer (pas même la table d'historique sur une base vide). Schéma en
    retard, vide ou divergent (somme de contrôle) : l'application refuse de démarrer, en donnant la version attendue
    (dernière migration embarquée), la version trouvée, les scripts en attente ou divergents et le diagnostic de
    Flyway. Un schéma plus récent que l'application est toléré, comme en migration au démarrage (retour arrière du
    jar, montée de version progressive) : les motifs `spring.flyway.ignore-migration-patterns` (défaut de Flyway
    `*:future`) s'appliquent.
  - Compte de migration distinct du compte applicatif : `spring.flyway.user` / `spring.flyway.password` (Spring
    Boot) ; le compte applicatif est celui de la source de données. Sans `spring.flyway.user`, la validation lit
    l'historique avec le compte applicatif, par le grant de lecture sur la table d'historique, **dans le schéma du
    propriétaire** : Flyway cherche sa table dans son schéma par défaut (le schéma courant de la connexion) et ne suit
    que les synonymes privés, pas les synonymes publics. Quand `ostore.database.oracle.schema-owner` est renseigné,
    l'application fixe donc le schéma de Flyway à celui du propriétaire (sauf `spring.flyway.default-schema`
    explicite) ; sans ces propriétés (droits et synonymes posés par le DBA), régler
    `spring.flyway.default-schema=<propriétaire>`.

Détails de style : [conventions/database.md](../conventions/database.md).
