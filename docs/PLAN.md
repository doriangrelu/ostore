# Plan directeur — OStore

## 1. Vision

OStore expose **une seule API JSON** (ADR-0014), décrite par le module contrat et par OpenAPI. Ses
sémantiques sont inspirées de S3 (buckets, clés, ETag, `Range`, multipart), sans compatibilité
protocolaire (ni XML, ni SigV4). Elle ajoute la notion de **transaction** :

- un client dépose un ou plusieurs fichiers dans une transaction ouverte ;
- les fichiers sont **en attente** (`PENDING`) tant que la transaction n'est pas validée ;
- un autre micro-service **valide** (`commit`) ou **annule** (`rollback`) la transaction ;
- sans validation avant l'échéance (`expiresAt`), la transaction **expire** : métadonnées et
  contenu physique sont **entièrement supprimés**.

Chaque réponse d'écriture renvoie : **identifiant de ressource** (`resourceId`), **clé**
(`bucket` + `key`), **ETag**, et **identifiant de transaction** s'il existe.

## 2. Périmètre v1

| Inclus | Exclu (v1) |
|---|---|
| Buckets : create, delete, get, list | Versioning, lifecycle, policies, ACL |
| Objets : put, get (+ Range), head, delete, list (V2), copy | — |
| Multipart upload à l'initiative du client, désactivable (ADR-0010) | ListMultipartUploads, UploadPartCopy (v1.1) |
| Métadonnées utilisateur `x-amz-meta-*` | Chiffrement serveur, réplication |
| Transactions : open, commit, rollback, expiration, consultation | IHM, multi-tenant avancé |
| Drivers : FileSystem, S3 | Autres drivers (Azure, GCS…) — via SPI |
| PostgreSQL, Oracle | Autres SGBD |

## 3. Modèle fonctionnel des transactions

```
            open (ttl)                 commit
   ┌──────────────────────► OPEN ─────────────────► COMMITTED
   │                          │  \
 client                       │   \ rollback
                              │    └─────────────► ROLLED_BACK ─┐
                              │ expiresAt dépassé               ├─► purge métadonnées + blobs
                              └──────────────────► EXPIRED ─────┘
```

Deux modes d'usage :

1. **Explicite** : `POST /api/v1/transactions` → `transactionId`, puis `PUT` d'objets avec l'en-tête
   `x-ostore-transaction-id`. Permet de regrouper plusieurs fichiers.
2. **Implicite** (fichier unitaire) : `PUT` avec `x-ostore-pending-ttl: PT15M` → la transaction est
   créée à la volée et son id renvoyé dans `x-ostore-transaction-id`.

En-têtes de réponse des opérations binaires (les opérations JSON les portent dans le corps) :
`x-ostore-resource-id`, `x-ostore-transaction-id`, `x-ostore-object-status`.

**Remplacement d'un objet existant dans une transaction** : chaque écriture crée une nouvelle
*version physique* (clé de stockage interne UUID, jamais la clé utilisateur). L'objet actif reste
servi jusqu'au commit, qui bascule atomiquement le pointeur. Rollback / expiration = suppression de
la seule version en attente. → Aucune perte de donnée en cas d'échec.

## 4. Architecture

### 4.1 Modules

Découpage **minimal** (directive utilisateur) : un module n'existe que s'il est publié ou
remplaçable séparément. Tout l'interne du backend vit dans **un seul module**, structuré par packages.

```
ostore/
├── ostore-contract                  # Publié seul : interfaces de ressources + DTO validés → clients, OpenAPI.
├── ostore-drivers/                  # Agrégateur des drivers de stockage (pom).
│   ├── ostore-driver-spi            # SPI StorageDriver + kit de conformité (test-jar).
│   ├── ostore-driver-filesystem     # Driver FileSystem (NIO, écriture atomique).
│   └── ostore-driver-s3             # Driver S3 (AWS SDK v2).
├── ostore-console                   # Console d'administration (SPA Svelte), retirable, désactivée par défaut.
└── ostore-server                    # Backend Spring Boot : domaine, cas d'usage, API, persistance, migrations.
```

Packages de `ostore-server` (racine `io.github.doriangrelu.ostore`) :

```
├── OStoreApplication
├── domain/                     # Modèle métier pur (records, value objects, règles)
├── application/                # Cas d'usage
│   ├── port/in/                #   interfaces des cas d'usage
│   └── port/out/               #   interfaces vers l'infrastructure
├── api/                        # Adaptateurs entrants
│   ├── rest/                   #   contrôleurs = implements des interfaces du contrat
└── infrastructure/             # Adaptateurs sortants + configuration Spring
    ├── persistence/            #   Spring Data JDBC
    ├── storage/                #   chargement des drivers, adaptation SPI → ports
    └── migration/              #   Flyway + rendu SQL
resources/db/migration/{postgresql,oracle}/
```

Les tests d'intégration (Testcontainers : PostgreSQL, Oracle Free, MinIO) vivent dans
`ostore-server` (suffixe `*IT`, exécutés par failsafe).

### 4.2 Règles de dépendances

```
 api ──────► application ──► domain
   │             │
   ▼             ▼
 contract     driver-spi ◄── driver-filesystem / driver-s3 (scope runtime pour le serveur)
 infrastructure ──► application, domain, driver-spi
```
- **Entre modules** : garanties par Maven. Le serveur ne voit les drivers fournis qu'en scope
  `runtime`, donc il ne peut coder que contre la SPI.
- **Entre packages** : garanties par **ArchUnit** (`ArchitectureTest`), qui fait échouer le build.

### 4.3 SPI de stockage (esquisse)

```java
/** Contrat d'un support physique de stockage. Implémentations découvertes par ServiceLoader / Spring. */
public interface StorageDriver {
    String id();                                                   // "filesystem", "s3", ...
    StoredBlob write(BlobLocation location, InputStream content, long expectedSize);
    InputStream read(BlobLocation location, Optional<ByteRange> range);
    void delete(BlobLocation location);                           // idempotent
    boolean exists(BlobLocation location);
}
```
Le driver ne connaît **ni** les transactions **ni** les clés utilisateur : il manipule des
`BlobLocation` opaques (UUID). Toute la logique métier reste dans `application`.

### 4.4 Cohérence base / stockage

1. Écriture : intention de purge validée, blob écrit (clé UUID), puis métadonnées insérées en transaction SQL
   qui annule l'intention. Échec → purge avancée ; arrêt du serveur → orphelin purgé à l'échéance (ADR-0006).
2. Suppression / rollback / expiration : métadonnées marquées + entrée dans `OST_BLOB_PURGE`
   dans la **même** transaction SQL ; un job supprime les blobs (idempotent, retry avec backoff).
3. Jobs planifiés (expiration, purge) sûrs en cluster, par lots : `FOR UPDATE SKIP LOCKED` pour l'expiration,
   réservation par mise à jour conditionnelle pour la purge (PostgreSQL et Oracle).

### 4.5 Modèle de données (esquisse, préfixe `OST_`)

| Table | Colonnes clés |
|---|---|
| `OST_BUCKET` | `ID`, `NAME` (UK), `DRIVER_ID`, `CREATED_AT`, `VERSION` |
| `OST_TRANSACTION` | `ID`, `STATUS`, `CREATED_AT`, `EXPIRES_AT`, `CLOSED_AT`, `CLIENT_REFERENCE`, `OPENED_BY_SUB`/`_NAME`, `CLOSED_BY_SUB`/`_NAME`, `EXTENDED_BY_SUB`/`_NAME`, `VERSION` |
| `OST_OBJECT` | `ID` (= resourceId), `BUCKET_ID`, `OBJECT_KEY`, `STATUS` (PENDING/ACTIVE/SUPERSEDED/DELETED), `TRANSACTION_ID`, `STORAGE_KEY`, `SIZE_BYTES`, `ETAG`, `CONTENT_TYPE`, `CREATED_AT`, `ACTIVATED_AT` |
| `OST_OBJECT_METADATA` | `OBJECT_ID`, `NAME`, `VALUE` |
| `OST_BLOB_PURGE` | `ID`, `DRIVER_ID`, `STORAGE_KEY`, `NOT_BEFORE`, `ATTEMPTS`, `LAST_ERROR` |
| `OST_UPLOAD` | `ID`, `BUCKET_ID`, `OBJECT_ID`, `REPLACES`, `TRANSACTION_ID`, `AUTO_COMMIT`, `STATUS` (OPEN/COMPLETED/ABORTED), `CREATED_AT`, `VERSION` (ADR-0010) |
| `OST_UPLOAD_PART` | `UPLOAD_ID`, `PART_NUMBER`, `DRIVER_ID`, `BLOB_PATH`, `SIZE_BYTES`, `MD5`, `CREATED_AT` (ADR-0010) |

Unicité « un seul objet ACTIVE par (bucket, clé) » : index unique partiel (PostgreSQL) /
index unique fonctionnel `CASE WHEN STATUS='ACTIVE' …` (Oracle).

Identifiants : **UUID v7** (triables dans le temps → index B-tree efficaces), stockés en `UUID`
(PostgreSQL) / `RAW(16)` (Oracle).

## 5. Roadmap par tranches verticales

En cohérence avec le trunk-based development (ADR-0012) et la stratégie de tests (ADR-0011), chaque
jalon est une **tranche verticale** : migration PG + Oracle → domaine → cas d'usage → API REST.
Chaque tranche est prouvée par des **TI traversants** et livrable sur `main`. Une tranche en cours
reste derrière un feature flag.

| Jalon | Tranche | TI traversants qui la prouvent |
|---|---|---|
| **M0 — Fondations** | Méthode, ADR, build, CI, qualité, skills | `./mvnw verify` vert, CI verte |
| **M1 — Buckets** | Socle technique (Spring Web, Spring Data JDBC, Flyway, Testcontainers) + buckets de bout en bout | Créer → lire → lister → supprimer, erreurs métier ; sur PostgreSQL **et** Oracle |
| **M2 — Objets** | SPI + drivers FileSystem et S3 ; put/get/head/delete/list/copy ; streaming | Aller-retour d'un fichier de plusieurs Go à mémoire bornée ; même scénario sur chaque driver |
| **M3 — Transactions** | open/commit/rollback/extend, visibilité, expiration, purge | Dépôt en attente → invisible → commit → visible ; dépôt → expiration → blob supprimé |
| **M3b — Durcissement** | Correctifs de la revue du 2026-11-27 : objets `PENDING` réservés à leur transaction, verrous, contenu jamais affiché, taille maximale, multipart S3 natif, copie native (ADR-0016 révisé, ADR-0018) | Règles `PENDING` et concurrence sur PG et Oracle ; dépôt trop gros refusé ; envoi S3 au-delà du seuil à mémoire bornée |
| **M4 — Console** | Console d'administration Svelte désactivable (ADR-0017) : buckets, objets, transactions ; liste des transactions et statistiques de bucket dans le contrat | Console servie si activée, `404` sinon ; liste des transactions filtrée ; spécification OpenAPI à jour |
| **M5 — Sécurité** | Authentification de l'API **et** de la console (ADR-0008) | Appels non authentifiés refusés ; console accessible après connexion |
| **M6 — Multipart** | Endpoints multipart JSON (flag, ADR-0010 révisé : parties assemblées en un seul blob à la finalisation, remplacement par envoi) ; console | Upload multipart parallèle et repris → lecture complète et par `Range` ; 600 Mio en parties parallèles à mémoire bornée (`MultipartPostgresIT`) |
| **M7 — Exploitation** | Sondes de santé, démarrage en validation (`migrate=false`), Oracle à deux comptes (tablespaces, droits, synonymes), rendu SQL des migrations (`render-sql`) | Oracle à deux comptes (`DeploymentOracleIT`) ; SQL rendu appliqué puis démarrage en validation (`RenderedSqlPostgresIT`, `RenderedSqlOracleIT`) ; schéma en retard refusé (`SchemaValidationPostgresIT`) ; sondes (`HealthPostgresIT`) |
| **M8 — Release OSS** | CONTRIBUTING, image Docker, workflow de release depuis un tag `vX.Y.Z` (jar, SHA-256, SQL PostgreSQL et Oracle, contrat OpenAPI, notes git-cliff, image `ghcr.io`, release GitHub), `CHANGELOG.md`, guide de publication ; **sans publication Maven** (décision du 2026-12-07) | Essai du workflow (`workflow_dispatch`, sans rien publier) puis release `v0.1.0` : fichiers et image vérifiés (à renseigner à la clôture de T8.5) |

Le détail des tâches est dans [TASKS.md](TASKS.md).

## 6. Risques identifiés

| Risque | Mitigation |
|---|---|
| Clés d'objet jusqu'à 1024 octets → limites de taille d'index (Oracle ~6,4 Ko, PG ~2,7 Ko) | `VARCHAR2(1024 CHAR)` OK en composite ; test explicite sur clés longues multi-octets |
| Divergence des scripts PG / Oracle | Tests de migration automatisés sur les 2 SGBD + même numérotation |
| Streaming et virtual threads | Pas de `synchronized` long ni de buffer mémoire ; preuve de charge légère en M6 : 600 Mio en parties parallèles à mémoire bornée (`MultipartPostgresIT`), sans outil de charge ✅ |
