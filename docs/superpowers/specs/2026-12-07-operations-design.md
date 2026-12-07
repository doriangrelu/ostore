# Exploitation (M7) — conception

## Intention

OStore se déploie chez des exploitants qui, souvent, n'autorisent pas une application à modifier son schéma : le DBA
applique lui-même le SQL, avec un compte propriétaire distinct du compte applicatif, des tablespaces dédiés et des
synonymes (ADR-0004, ADR-0005). Aujourd'hui, seule la migration au démarrage existe ; les tablespaces sont paramétrés
mais jamais prouvés, les synonymes et grants prévus par l'ADR-0005 n'existent pas, et aucune sonde ne permet à un
orchestrateur de savoir si l'instance est prête.

Décisions de l'utilisateur (2026-12-07, formulaires) :

- périmètre : **rendu SQL, tablespaces et synonymes Oracle, sonde de santé** ; métriques dans un jalon ultérieur ;
- rendu SQL par une **commande du jar** (`render-sql`), **hors ligne** : la version de départ est un argument
  (`--from`), aucune connexion à la base ;
- synonymes et grants **comme l'ADR-0005** : locations Flyway optionnelles de scripts répétables, activées par
  configuration ; migration avec le compte propriétaire, exécution avec le compte applicatif ;
- schéma appliqué à part : l'application **valide** le schéma au démarrage sans le migrer, et refuse de démarrer s'il
  n'est pas à jour ;
- santé : `/actuator/health` sur le **même port**, ouvert sans jeton, **base seule** (pas de sonde du stockage).

- **Objectifs :** un DBA obtient le SQL exact (complet ou incrémental) à appliquer, placeholders résolus, puis
  l'application démarre dessus sans rien re-migrer ; un déploiement Oracle à deux comptes, tablespaces dédiés et
  synonymes fonctionne et est prouvé par un TI ; un orchestrateur dispose de sondes liveness et readiness.
- **Non-objectifs :** métriques (Micrometer/Prometheus) ; sonde du stockage ; rendu d'un « undo » ; lecture de l'état de
  la base par `render-sql` ; outil de déploiement du SQL.
- **Anti-objectifs :** un SQL rendu qui diverge de ce que Flyway exécuterait (texte ou somme de contrôle) ; une
  application qui démarre sur un schéma en retard ; une sonde qui expose des détails internes sans jeton.

## Approches

### Rendu SQL

| Approche | + | − |
|---|---|---|
| **Commande du jar, hors ligne** (retenue) | Le DBA n'a besoin que du jar ; même scripts et même résolution que Flyway ; incrémental par `--from` | Écrire la ligne d'historique Flyway (somme de contrôle) nous-mêmes |
| Scripts bruts publiés à la release | Aucun code | Placeholders à remplacer à la main ; pas d'historique Flyway, donc démarrage impossible en validation |
| Goal Maven | Outillage standard | Exige le code source et Maven chez l'exploitant |

### Synonymes

ADR-0005 conservé (locations optionnelles `R__`), plutôt qu'un `CURRENT_SCHEMA` à la connexion : c'est ce que l'ADR
prévoyait et ce que les DBA Oracle attendent ; le `CURRENT_SCHEMA` reste possible par l'URL JDBC sans travail de notre
part.

### Santé

Actuator sur le port de l'API, base seule : aucune évolution de la SPI ; la sonde du stockage, qui demanderait une
méthode facultative par driver, est écartée pour ce jalon.

## Conception

### Commande `render-sql`

```
java -jar ostore-server.jar render-sql --vendor oracle|postgresql [--from <version>] [--to <version>]
    [--table-tablespace X] [--index-tablespace Y]
    [--schema-owner O --app-user A --synonym-type PRIVATE|PUBLIC] [--grants] [--synonyms]
    [--history-table OST_SCHEMA_HISTORY] [--output fichier.sql]
```

- Détectée dans `main` avant tout démarrage de Spring : la commande ne démarre ni serveur web ni contexte, n'ouvre
  aucune connexion, et sort avec un code non nul sur argument invalide (message d'aide).
- Lit les mêmes ressources que Flyway (`db/migration/{vendor}`, et les locations optionnelles si demandées), dans
  l'ordre de Flyway, versions strictement supérieures à `--from` (toutes si absent) et inférieures ou égales à `--to`.
- Résout les placeholders comme l'application : clauses de tablespace construites et validées par les mêmes règles que
  `DatabaseProperties` (identifiant SQL), placeholders des synonymes et grants.
- Pour chaque script : un en-tête de commentaire (version, fichier), le SQL résolu, puis l'`INSERT` dans la table
  d'historique Flyway avec **la somme de contrôle que Flyway calcule** pour ce script ; sans `--from`, la création de la
  table d'historique en tête, dans la forme que Flyway crée pour ce SGBD (casse native, ADR-0005 : `OST_SCHEMA_HISTORY`
  / `ost_schema_history`).
- Les scripts répétables (`R__`) sont rendus en fin de fichier avec leur ligne d'historique.
- Preuve de non-divergence : un TI rend le SQL complet, l'applique par JDBC sur une base vide, démarre l'application en
  validation, et compare le schéma (tables, index, contraintes) à celui d'une base migrée par Flyway ; idem en
  incrémental (`--from` une version intermédiaire sur une base migrée jusque-là).

### Démarrage sans migration

- `ostore.database.migrate` (défaut `true`) : `false` → Flyway **valide** au démarrage (`validate`, migrations en
  attente comprises) et l'application refuse de démarrer, avec un message qui dit la version attendue et la version
  trouvée.
- Compte de migration distinct : `spring.flyway.user` / `spring.flyway.password` (Spring Boot), documenté ; le compte
  applicatif est celui de la source de données.

### Oracle : tablespaces, grants et synonymes

- Tablespaces : déjà en place (placeholders, `USING INDEX`) ; ce jalon les **prouve** : TI Oracle avec deux
  tablespaces créés pour le test, vérification dans `USER_TABLES` / `USER_INDEXES` que chaque table et chaque index
  (PK et UK comprises) est dans le bon tablespace.
- Grants et synonymes : `db/optional/oracle/grants/R__ostore_grants.sql` et
  `db/optional/oracle/synonyms/R__ostore_synonyms.sql`, paramétrés par `${ostore_schema_owner}`,
  `${ostore_app_user}`, `${ostore_synonym_type}` ; ajoutés aux locations Flyway par
  `ostore.database.oracle.grants=true` et `ostore.database.oracle.synonyms=true` (défaut `false`), qui exigent
  `schema-owner` et `app-user` (vérifié au démarrage). Ils couvrent toutes les tables `OST_*`, séquences comprises, et
  la table d'historique (lecture seule) pour que la validation au démarrage passe avec le compte applicatif.
- Privilèges requis du propriétaire (`CREATE ANY SYNONYM` pour `PRIVATE` dans le schéma applicatif,
  `CREATE PUBLIC SYNONYM` pour `PUBLIC`) : documentés.
- TI Oracle à deux comptes : migration par le propriétaire avec grants et synonymes, exécution par l'applicatif, un
  scénario d'API traversant (bucket, objet, transaction) ; en `PUBLIC` et en `PRIVATE`.
- Revue des migrations existantes : toute table, tout index ou toute séquence Oracle sans placeholder est corrigé par
  une **nouvelle** migration (une migration publiée ne change jamais) ; à défaut de besoin, rien.

### Santé

- `spring-boot-starter-actuator` ; seul l'endpoint `health` exposé, avec les groupes `liveness` et `readiness`
  (`/actuator/health/liveness`, `/actuator/health/readiness`) ; readiness inclut la base ; détails jamais montrés.
- Ouvert sans jeton dans la chaîne de sécurité de l'API et de la console ; tout autre chemin `/actuator/**` refusé.
- Image Docker et `deploy/docker-compose.yml` : `HEALTHCHECK` sur la readiness.

### Doc

ADR-0005 (rendu hors ligne, `migrate=false`, propriétés des grants et synonymes) ; nouvel ADR « Sondes de santé » ;
guide `deploiement.md` (sections Base de données, Oracle à deux comptes, sondes) ; `configuration.md` ;
`conventions/database.md` ; PLAN (M7) ; TASKS (tâches M7) ; README (commande).

## Précisions (relecture de conception, choix de Claude à vérifier)

- **Deux comptes sans synonyme** (« accès qualifié » de l'ADR-0005) : pas de qualification des noms dans le code ;
  le compte applicatif fixe le schéma par `spring.datasource.hikari.connection-init-sql=ALTER SESSION SET
  CURRENT_SCHEMA=<propriétaire>`, documenté et couvert par le TI à deux comptes (cas `PRIVATE`, `PUBLIC`, sans
  synonyme).
- **Ligne d'historique rendue** : colonnes de la version de Flyway embarquée ; `installed_rank` calculé en SQL
  (`MAX + 1`), `installed_by` = utilisateur de la session (`USER` / `current_user`), `execution_time` = 0,
  `success` = vrai. Le critère est que Flyway `validate` passe et qu'un démarrage ultérieur en `migrate=true` ne
  rejoue rien : le TI le prouve, et compare les lignes d'historique (version, script, type, checksum) à celles d'une
  base migrée par Flyway avec les mêmes placeholders.
- **Scripts répétables** : rendus seulement quand leur location est demandée (`--grants`, `--synonyms`) ; leur
  ligne d'historique remplace la précédente du même script (suppression puis insertion) ; somme de contrôle identique
  à celle que Flyway stocke pour ces placeholders (le TI le vérifie).
- **Démarrage `migrate=false`** : validation par Flyway avec le compte qu'il utilise (`spring.flyway.user` s'il est
  fourni, sinon la source de données, qui lit alors l'historique par grant et synonyme) ; un répétable activé mais non
  appliqué compte comme en attente, donc refus de démarrer. Message propre à OStore : version attendue (dernière
  migration embarquée) et version trouvée, plus la liste des scripts en attente ou divergents.
- **Format du SQL rendu** : instructions terminées par `;`, sans bloc PL/SQL (les scripts de grants et synonymes
  listent chaque objet explicitement ; le skill `db-migration` impose de les compléter à chaque nouvelle table) ;
  exécutable tel quel par SQL*Plus, SQLcl et psql ; le TI l'applique en le découpant avec le parseur de Flyway ou un
  découpage simple sur `;` en fin de ligne.
- **Versions de `--from` / `--to`** : toute version Flyway (`1.8.0.005`, `1.8.0`…), comparée selon l'ordre de Flyway
  (`1.8.0` est inférieure à `1.8.0.001`) ; une version inconnue est acceptée si elle s'ordonne, l'aide le précise.
- **TI Oracle** : les TI Oracle existants (Testcontainers) servent de base ; la création des comptes et tablespaces
  de test (script d'initialisation en compte privilégié) fait partie du travail.
- **Actuator** : seul `health` est exposé ; tout autre `/actuator/**` répond `404` comme un chemin inconnu.
- **`HEALTHCHECK`** : si l'image `eclipse-temurin:25-jre` n'a ni `curl` ni `wget`, le réalisateur choisit un moyen
  sans alourdir l'image (le dire au plan).

### Précisions de réalisation (2026-12-07)

Constatées à la réalisation du jalon ; elles complètent les décisions ci-dessus sans les réécrire.

- **Historique de Flyway sur Oracle** : le compte applicatif lit l'historique par le grant posé dans le schéma du
  propriétaire. Le schéma par défaut de Flyway est le propriétaire (`schema-owner`), sauf si
  `spring.flyway.default-schema` est réglé : Flyway ne suit pas les synonymes publics.
- **Pas d'option `--history-table`** : l'application utilise toujours `OST_SCHEMA_HISTORY` (casse native) ; un autre nom
  donnerait un schéma qu'elle refuserait.
- **Schéma plus récent que le jar** : toléré avec `migrate=false` (motifs d'ignorance par défaut de Flyway) ; une
  migration en attente ou divergente est refusée.
- **`${ostore_synonym_type}`** vaut `PUBLIC` ou rien : Oracle n'a pas de `CREATE PRIVATE SYNONYM`.

## Laissé au réalisateur

Noms exacts des classes et options secondaires de la commande, forme exacte de l'aide, découpage en tâches, manière de
calculer la somme de contrôle Flyway (API publique si elle existe, sinon la classe interne avec un test qui la compare à
Flyway), manière de comparer deux schémas dans le TI.
