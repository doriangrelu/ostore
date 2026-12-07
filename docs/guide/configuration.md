# Configuration

OStore est une application Spring Boot : tout réglage se donne dans `application.yml`, en argument
(`--ostore.limits.max-object-size=5GB`) ou en **variable d'environnement** (`OSTORE_LIMITS_MAX_OBJECT_SIZE=5GB`,
points et tirets remplacés par des `_`). Les valeurs par défaut sont dans
[`application.yml`](../../ostore-server/src/main/resources/application.yml), commentées.

## Serveur

| Propriété | Défaut | Rôle |
|---|---|---|
| `server.address` | toutes les interfaces (IPv4 et IPv6) si la sécurité est active, `127.0.0.1` sinon | Interface d'écoute (ADR-0008). L'image Docker la met à `0.0.0.0` |
| `ostore.security.enabled` | `true` | Authentification de l'API par jeton OAuth2 ([ADR-0008](../adr/0008-api-authentication.md)). `false` : API ouverte, pour le développement seulement |
| `ostore.security.token-type` | `jwt` | `jwt` (`spring.security.oauth2.resourceserver.jwt.issuer-uri`) ou `opaque` (`…opaquetoken.introspection-uri`, `client-id`, `client-secret`). Sécurité active sans ces réglages : démarrage refusé |
| `spring.security.oauth2.resourceserver.jwt.audiences` | — | Audiences acceptées (JWT) : à renseigner dès que le fournisseur émet des jetons pour d'autres applications, sinon leurs jetons sont acceptés |
| `ostore.security.authorities.claim` | `scope` | Claim des droits, chemin à points (ex. `realm_access.roles`) |
| `ostore.security.authorities.read` / `write` / `admin` | `ostore.read` / `ostore.write` / `ostore.admin` | Valeurs du claim qui donnent chaque droit |
| `server.port` | `8080` | Port HTTP |
| `ostore.console.enabled` | `false` | Console d'administration sous `/console` ([détails](../console.md)) |
| `spring.security.oauth2.client.registration.ostore-console.*` | — | Client de la console (`client-id`, `client-secret`, `scope=openid,profile`, `provider`), exigé si la console et la sécurité sont actives ([ADR-0008](../adr/0008-api-authentication.md) §4) |
| `spring.security.oauth2.client.provider.ostore-console.issuer-uri` | — | Fournisseur d'identité de la console, en général l'émetteur des jetons de l'API |
| `server.servlet.session.timeout` | `30m` | Durée d'inactivité d'une session de la console ; les droits sont fixés à la connexion |
| `management.endpoints.web.exposure.include` | `health` | Endpoints d'Actuator exposés : seules les sondes de santé, publiques et sans détail (`/actuator/health/liveness`, `/actuator/health/readiness`, [ADR-0020](../adr/0020-health-probes.md)) ; autre valeur déconseillée, ces chemins étant ouverts sans authentification |

Les requêtes et tâches planifiées s'exécutent sur des **virtual threads**.

## Base de données

Les métadonnées vivent en **PostgreSQL** ou **Oracle** ; le SGBD est détecté par l'URL JDBC. Le schéma est créé et
migré par Flyway au démarrage ; un schéma appliqué à part (par le DBA) est seulement validé
([ADR-0005](../adr/0005-database-migrations.md)).

| Propriété | Exemple |
|---|---|
| `spring.datasource.url` | `jdbc:postgresql://db:5432/ostore` ou `jdbc:oracle:thin:@//db:1521/FREEPDB1` |
| `spring.datasource.username` / `password` | Compte de l'application : propriétaire du schéma, ou compte applicatif (Oracle à deux comptes) |
| `spring.datasource.hikari.maximum-pool-size` | `10` par défaut |
| `spring.datasource.hikari.connection-timeout` | `30000` (millisecondes) |
| `ostore.database.migrate` | `true` (défaut) : migration au démarrage ; `false` : schéma appliqué à part, validé au démarrage, refus de démarrer s'il est en retard ou divergent (un schéma plus récent est toléré) |
| `spring.flyway.user` / `spring.flyway.password` | Compte de migration ou de validation, s'il diffère du compte de la source de données |

**Dimensionner le pool** : avec les virtual threads, rien ne borne les requêtes simultanées ; au-delà du pool, une
requête attend une connexion puis échoue. Un dépôt ne tient aucune connexion pendant l'envoi du contenu. À régler
selon la base et le nombre d'instances d'OStore.

### Oracle : tablespaces, droits et synonymes

| Propriété | Rôle |
|---|---|
| `ostore.database.table-tablespace` | Tablespace des tables (vide : celui du schéma) |
| `ostore.database.index-tablespace` | Tablespace des index (vide : celui du schéma) |
| `ostore.database.oracle.grants` | `true` : le propriétaire donne au compte applicatif la lecture et l'écriture des tables, la lecture de l'historique (`false` par défaut) |
| `ostore.database.oracle.synonyms` | `true` : le propriétaire crée un synonyme de chaque table pour le compte applicatif (`false` par défaut) ; sans `grants: true`, le DBA donne les droits lui-même |
| `ostore.database.oracle.synonym-type` | `PRIVATE` (défaut, dans le schéma du compte applicatif) ou `PUBLIC` |
| `ostore.database.oracle.schema-owner` | Propriétaire du schéma, exigé par `grants` ou `synonyms` ; schéma de Flyway par défaut |
| `ostore.database.oracle.app-user` | Compte applicatif, exigé par `grants` ou `synonyms` |

Les noms (tablespaces, propriétaire, compte applicatif) sont des identifiants SQL simples, sans guillemets : un autre
nom refuse le démarrage. Droits et synonymes ne s'appliquent qu'à Oracle. Mise en œuvre : guide de
[déploiement](deploiement.md#oracle-à-deux-comptes).

Voir les [conventions de base de données](../conventions/database.md).

## Stockage des contenus

Les contenus sont écrits par des **instances de drivers** nommées ([ADR-0007](../adr/0007-storage-driver-spi.md)) :

```yaml
ostore:
  storage:
    default-driver: local          # instance attribuée aux nouveaux buckets
    drivers:
      local:
        type: filesystem
        layout: date               # facultatif : date | hashed | flat
        properties:
          root: ./data/blobs
      archive:
        type: s3
        properties:
          bucket: ostore-archive
          region: eu-west-3
          prefix: prod/
          endpoint: https://s3.example.org    # facultatif (MinIO, Ceph…)
          path-style: "true"                  # facultatif, utile hors AWS
          access-key: …                       # facultatif : sinon chaîne d'identifiants AWS par défaut
          secret-key: …
          multipart-threshold-mb: 64
          part-size-mb: 64
```

Un bucket est lié à une instance à sa création (`GET /api/v1/drivers` les liste, **sans** les identifiants).

### Driver `filesystem`

| Propriété | Rôle |
|---|---|
| `root` | Dossier racine des contenus (obligatoire). Écriture atomique. À placer sur un volume persistant |

### Driver `s3`

| Propriété | Défaut | Rôle |
|---|---|---|
| `bucket` | — (obligatoire) | Bucket S3 qui reçoit les contenus |
| `region` | `us-east-1` | Région |
| `prefix` | vide | Préfixe de toutes les clés |
| `endpoint` | AWS | Point d'accès d'un stockage compatible S3 |
| `path-style` | `false` | Adressage par chemin (souvent requis hors AWS) |
| `access-key`, `secret-key` | chaîne AWS | Identifiants ; les deux ou aucun |
| `multipart-threshold-mb` | `64` | Taille à partir de laquelle l'envoi passe en multipart natif S3 |
| `part-size-mb` | `64` | Taille d'une partie du multipart natif |
| `staging-directory` | dossier temporaire de la JVM | Dossier de mise en attente d'un envoi multipart |
| `max-connections` | `50` | Connexions HTTP simultanées vers S3 |
| `connection-acquisition-timeout` | `PT10S` | Attente d'une connexion du pool |
| `connection-timeout` | `PT2S` | Établissement de la connexion |
| `socket-timeout` | `PT30S` | Inactivité de la socket |

La copie d'objet utilise l'opération native du backend quand elle existe
([ADR-0018](../adr/0018-object-size-and-native-storage-operations.md)).

### Stratégies de chemins (`layout`)

Le chemin d'un blob est calculé à l'écriture puis **stocké en base** : changer la stratégie ne déplace rien.

| Stratégie | Chemin | Usage |
|---|---|---|
| `date` (défaut) | `année/mois/jour/<uuid>` | Lisible, purge et sauvegarde par période |
| `hashed` | `xx/yy/<id>` (`xx`, `yy` : derniers caractères de l'identifiant) | Très grand nombre de fichiers : répartit les dossiers |
| `flat` | `<uuid>` | Simple |

## Limites

| Propriété | Défaut | Rôle |
|---|---|---|
| `ostore.limits.max-object-size` | `10GB` | Taille maximale d'un objet, en unités binaires (10GB = 10 Gio) ; `413` avant d'écrire |

## Transactions

| Propriété | Défaut | Rôle |
|---|---|---|
| `ostore.transactions.default-ttl` | `PT15M` | Durée de vie par défaut |
| `ostore.transactions.max-ttl` | `P1D` | Durée maximale, prolongations comprises |
| `ostore.transactions.expiration-interval` | `PT30S` | Fréquence du job d'expiration |
| `ostore.transactions.expiration-batch-size` | `100` | Transactions traitées par passage |

## Envoi en plusieurs parties

Voir le [guide](multipart.md) et [ADR-0010](../adr/0010-multipart-upload.md).

| Propriété | Défaut | Rôle |
|---|---|---|
| `ostore.multipart.enabled` | `true` | `false` : les routes d'envoi en parties répondent `501 MULTIPART_DISABLED` |
| `ostore.multipart.default-ttl` | `PT24H` | Durée de la transaction interne d'un envoi démarré sans en-tête transactionnel ; au plus `ostore.transactions.max-ttl` (démarrage refusé sinon) |
| `ostore.multipart.min-part-size` | `5MB` | Taille minimale de chaque partie sauf la dernière, en unités binaires (5MB = 5 Mio, minimum de S3) |

La taille totale reste bornée par `ostore.limits.max-object-size`.

## Purge des contenus

Un blob remplacé, supprimé ou jamais enregistré est supprimé de façon **asynchrone et idempotente**
([ADR-0006](../adr/0006-transaction-model.md)). La base fait foi ; le stockage est nettoyé ensuite.

| Propriété | Défaut | Rôle |
|---|---|---|
| `ostore.purge.interval` | `PT30S` | Fréquence du job |
| `ostore.purge.batch-size` | `100` | Blobs traités par passage |
| `ostore.purge.max-backoff` | `PT1H` | Délai maximal entre deux essais d'un blob en échec |
| `ostore.purge.delay` | `PT1M` | Délai de grâce : une lecture en cours peut finir |
| `ostore.purge.orphan-delay` | `PT24H` | Purge d'un blob écrit mais jamais enregistré (arrêt pendant un dépôt) ; plus long que tout dépôt |

Les jobs sont **sûrs en cluster** : plusieurs instances d'OStore peuvent partager la même base sans traiter deux fois
le même élément.

## Documentation OpenAPI

`springdoc.paths-to-match: /api/**` : seule l'API REST est décrite.
