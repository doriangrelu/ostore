# Déploiement

## Sécurité

> 🔐 **L'API est authentifiée par jeton OAuth2**, JWT ou opaque ([ADR-0008](../adr/0008-api-authentication.md)) :
> sécurité active par défaut, OStore écoute alors sur toutes les interfaces. La console connecte l'administrateur par
> code d'autorisation OIDC et n'affiche que les actions que ses droits permettent ([console](../console.md)).
> Réglages : [configuration](configuration.md).

- Sécurité coupée (`ostore.security.enabled=false`) : quiconque atteint le port peut lire, remplacer et supprimer tous
  les objets. OStore n'écoute alors que sur `127.0.0.1` ; dans Docker, publier le port sur une interface de confiance
  (`-p 127.0.0.1:8080:8080`), jamais sur Internet.
- Les identifiants du driver S3 ne sont jamais renvoyés par l'API, mais restent en clair dans la configuration :
  les fournir par secret ou variable d'environnement, pas dans une image ni un dépôt.

## Image Docker

L'image est publiée dans le registre GitHub par [`docker.yml`](../../.github/workflows/docker.yml) :

```
ghcr.io/doriangrelu/ostore
```

| Tag | Contenu | Publié quand |
|---|---|---|
| `edge` | Dernier état de `main` | Chaque push sur `main` |
| `sha-<commit>` | Un commit précis | Chaque publication |
| `1.2.3`, `1.2`, `1`, `latest` | Une release | Le workflow de release (tag Git `v1.2.3`), avec le jar attaché à la release. Pour une `0.x`, seuls `0.1.0` et `0.1` sont publiés : ni tag majeur ni `latest` |

Plateformes : `linux/amd64` et `linux/arm64`. Épingler une version précise (ou un `sha-…`) en production ;
`edge` et `latest` bougent.

Le premier déploiement d'un dépôt : la publication crée le paquet **privé**. Pour le rendre public :
*GitHub → Packages → ostore → Package settings → Change visibility*.

### Ce que contient l'image

- JRE 25 (Eclipse Temurin) et le jar d'OStore, console comprise (désactivée tant qu'on ne l'active pas) ;
- utilisateur sans privilèges (`uid 10001`) ;
- port `8080`, volume `/app/data` (dossier des contenus du driver `filesystem` par défaut, `./data/blobs`) ;
- `SERVER_ADDRESS=0.0.0.0`, nécessaire pour que le port publié soit joignable.

Toute la configuration passe par des [variables d'environnement](configuration.md) (`SPRING_DATASOURCE_URL`,
`OSTORE_STORAGE_DEFAULT_DRIVER`…) ou un `application.yml` monté et désigné par
`SPRING_CONFIG_ADDITIONAL_LOCATION=file:/config/`.

Ajouter des options JVM : `JAVA_TOOL_OPTIONS`. La mémoire du tas est fixée à 75 % de celle du conteneur.

### Construire l'image soi-même

L'image ne contient que le jar : le construire d'abord.

```bash
./mvnw -B -ntp -DskipTests package
docker build -t ostore .
```

## Docker Compose

[`deploy/docker-compose.yml`](../../deploy/docker-compose.yml) : OStore sécurisé, PostgreSQL 18, un Keycloak
d'exemple, un volume pour la base et un pour les contenus, ports liés à `127.0.0.1`.

```bash
docker compose -f deploy/docker-compose.yml up -d
docker compose -f deploy/docker-compose.yml logs -f ostore
```

OStore démarre une fois la base et Keycloak prêts (une minute environ au premier lancement). Une image construite
localement remplace celle du registre par `OSTORE_IMAGE=ostore docker compose -f deploy/docker-compose.yml up -d`.

> ⚠️ **Exemple local.** Keycloak tourne en mode développement, et les mots de passe et secrets sont des valeurs de
> démonstration : les changer, et utiliser un fournisseur d'identité de
> production, pour tout autre usage.

### Keycloak d'exemple

Keycloak est joint à `http://keycloak.localhost:8180` par le navigateur comme par OStore : les navigateurs et `curl`
envoient `*.localhost` sur la boucle locale, et le réseau Docker donne ce nom au conteneur Keycloak. L'émetteur des
jetons est donc le même des deux côtés. Administration de Keycloak : `http://keycloak.localhost:8180/admin/`
(`admin` / `admin`).

Le realm `ostore` ([`deploy/keycloak/ostore-realm.json`](../../deploy/keycloak/ostore-realm.json)) donne les droits
par des rôles de realm, lus dans le claim `realm_access.roles`
([`deploy/ostore/application.yml`](../../deploy/ostore/application.yml), monté dans `/app/config`) :

| Rôle | Droit OStore |
|---|---|
| `ostore-read` | Lecture |
| `ostore-write` | Écriture (lecture comprise) |
| `ostore-admin` | Administration (tous les droits) |

Les rôles de realm vont dans les jetons de tous les clients du realm : OStore n'accepte donc que les jetons émis pour
lui (audience `ostore`, ajoutée par la portée `ostore-audience` des clients d'exemple, et
`spring.security.oauth2.resourceserver.jwt.audiences`). À reprendre avec tout fournisseur partagé entre applications.

Le realm n'est importé qu'au premier démarrage de Keycloak : après l'avoir modifié, recréer le conteneur
(`docker compose -f deploy/docker-compose.yml up -d --force-recreate keycloak`).

| Compte | Type | Rôles | Usage |
|---|---|---|---|
| `admin` / `admin` | Utilisateur | `ostore-admin` | Console, toutes les actions |
| `reader` / `reader` | Utilisateur | `ostore-read` | Console en lecture seule |
| `demo-app` / `demo-app-secret` | Client (service) | `ostore-read`, `ostore-write` | Application qui dépose et lit des objets |
| `demo-admin` / `demo-admin-secret` | Client (service) | `ostore-admin` | Outil d'administration (buckets, drivers, réglages de stockage) |

Console : <http://localhost:8080/console/>, se connecter avec `admin` ou `reader`.

Appeler l'API avec des jetons de clients (`jq` extrait le jeton de la réponse) :

```bash
KC=http://keycloak.localhost:8180/realms/ostore/protocol/openid-connect/token
ADMIN_TOKEN=$(curl -s $KC -d grant_type=client_credentials \
  -d client_id=demo-admin -d client_secret=demo-admin-secret | jq -r .access_token)
TOKEN=$(curl -s $KC -d grant_type=client_credentials \
  -d client_id=demo-app -d client_secret=demo-app-secret | jq -r .access_token)

# 201 : la création d'un bucket relève de l'administration
curl -i -X POST http://127.0.0.1:8080/api/v1/buckets -H "Authorization: Bearer $ADMIN_TOKEN" \
  -H 'Content-Type: application/json' -d '{"name":"demo"}'

# 201 : l'application dépose un objet dans le bucket
echo Bonjour > bonjour.txt
curl -i -X POST 'http://127.0.0.1:8080/api/v1/buckets/demo/objects?name=bonjour.txt' \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: text/plain' --data-binary @bonjour.txt

# 403 : la liste des drivers relève de l'administration
curl -i http://127.0.0.1:8080/api/v1/drivers -H "Authorization: Bearer $TOKEN"
```

## Base de données

- PostgreSQL ou Oracle : voir [Configuration](configuration.md#base-de-données).
- Deux chemins. Par défaut, Flyway crée ou migre le schéma au démarrage ; le compte qui migre (`spring.flyway.user`,
  sinon celui de la source de données) doit donc pouvoir créer des objets de schéma.
- Chemin recommandé quand l'application ne doit pas modifier son schéma : **rendre** les migrations en SQL
  (`render-sql`), les **appliquer** avec le compte propriétaire, **démarrer** l'application avec
  `ostore.database.migrate=false` sous le compte applicatif, puis **vérifier les [sondes](#sondes)** : voir
  [Appliquer le schéma à part](#appliquer-le-schéma-à-part).
- Sauvegarder **la base et les contenus ensemble** : la base décrit ce que les contenus représentent.

### Appliquer le schéma à part

Quand l'application ne doit pas modifier son schéma, le DBA applique lui-même le SQL rendu par le jar, puis
l'application démarre en **validation** (`ostore.database.migrate=false`) : elle vérifie que le schéma est à jour et
refuse de démarrer sinon ([ADR-0005](../adr/0005-database-migrations.md)).

```bash
# Installation : tout le schéma, table d'historique de Flyway comprise
java -jar ostore-server.jar render-sql --vendor oracle \
    --table-tablespace OSTORE_DATA --index-tablespace OSTORE_IDX --output ostore-1.8.0.sql

# Montée de version : seulement les migrations postérieures à la version installée
java -jar ostore-server.jar render-sql --vendor postgresql --from 1.7.0.006 --output ostore-upgrade.sql

# Même commande depuis l'image
docker run --rm ghcr.io/doriangrelu/ostore render-sql --vendor postgresql > ostore.sql
```

- **Hors ligne** : la commande n'ouvre aucune connexion et ne démarre pas l'application. Elle lit les scripts embarqués
  dans le jar, dans l'ordre de Flyway, et résout leurs placeholders comme l'application (mêmes options, mêmes
  validations que `ostore.database.*`). `--help` liste les options ; code de sortie `0` si le SQL est rendu, `2` sur
  un argument invalide (aide sur la sortie d'erreur), `1` si le rendu échoue.
- **Versions** : `--from` est la dernière version déjà appliquée, celle de la dernière ligne versionnée de
  `OST_SCHEMA_HISTORY` dans l'ordre de `installed_rank` ; seules les versions strictement postérieures sont rendues,
  jusqu'à `--to` inclus s'il est donné (`--from` postérieur à `--to` : argument invalide). Les versions se comparent
  comme dans Flyway (`1.8.0` précède `1.8.0.001`). Sans `--from`, le SQL commence par la création de la table
  d'historique.
- **Contenu** : pour chaque script, un commentaire qui donne sa version (sa description pour un répétable) et son
  fichier (`-- 1.8.0.001 V1_8_0_001__upload_tables.sql`), son SQL, puis la ligne d'historique que Flyway écrirait (même
  version, description, script et somme de contrôle ; rang suivant, utilisateur de la session, durée nulle).
  Instructions terminées par `;`, sans bloc PL/SQL : exécutable tel quel par `psql`, SQL\*Plus ou SQLcl. L'en-tête du
  fichier rappelle comment l'exécuter.
- **Arrêt à la première erreur** : indispensable, sinon un script en échec serait suivi de sa ligne d'historique, et
  l'application validerait au démarrage un schéma incomplet.
  - PostgreSQL : `psql -v ON_ERROR_STOP=1 --single-transaction -f ostore.sql`. Le DDL de PostgreSQL étant
    transactionnel, une erreur n'applique rien.
  - Oracle : le fichier commence par les directives SQL\*Plus `WHENEVER SQLERROR EXIT FAILURE ROLLBACK` (arrêt à la
    première erreur) et `SET DEFINE OFF` (`&` non interprété), et finit par `COMMIT;` puis `EXIT` (SQL\*Plus rend la main au
    shell, sans `</dev/null`). Les exécuter avec SQL\*Plus ou SQLcl (`sqlplus OSTORE_OWNER@ORCL @ostore.sql`) ; un autre outil doit s'arrêter de même à la première erreur.
    Oracle valide chaque instruction DDL : un script interrompu en cours de route laisse ses premières instructions
    en place, à défaire avant d'appliquer de nouveau le SQL rendu avec `--from` la dernière version de
    `OST_SCHEMA_HISTORY`.
- **Encodage** : le fichier est en UTF-8 (commentaires des tables accentués). Client SQL\*Plus en UTF-8
  (`NLS_LANG=.AL32UTF8`, par exemple `NLS_LANG=FRENCH_FRANCE.AL32UTF8`) ; pour `psql` sur un poste qui n'est pas en
  UTF-8, `PGCLIENTENCODING=UTF8`.
- **Compte** : le SQL s'exécute avec le compte **propriétaire** du schéma ; les noms ne sont pas qualifiés.
- **Oracle à deux comptes** : `--grants`, `--synonyms`, `--schema-owner`, `--app-user` et `--synonym-type`
  ajoutent, en fin de fichier, les scripts répétables des droits et des synonymes. Leur ligne d'historique remplace
  celle du même script : pour changer de forme de synonymes, rendre de nouveau avec `--from` la dernière version
  installée (seuls les répétables sont alors rendus) et l'appliquer.
- Démarrer ensuite l'application avec `ostore.database.migrate=false` et **les mêmes options** de déploiement
  (tablespaces, `ostore.database.oracle.*`) : Flyway valide les sommes de contrôle, y compris celles des répétables,
  qui dépendent des valeurs de leurs placeholders.
- La readiness (`/actuator/health/readiness`, voir [Sondes](#sondes)) passe à `200` une fois l'application démarrée :
  un schéma en retard ou divergent l'en empêche dès le démarrage.

### Oracle à deux comptes

Un compte **propriétaire** porte le schéma et le migre ; un compte **applicatif**, celui de la source de données, ne
fait que lire et écrire les tables ([ADR-0005](../adr/0005-database-migrations.md)). Le propriétaire donne les droits
et crée les synonymes par deux scripts répétables, ajoutés aux migrations par configuration :

```yaml
spring:
  datasource:
    username: OSTORE_APP          # compte applicatif
  flyway:
    user: OSTORE_OWNER            # compte propriétaire, qui migre
ostore:
  database:
    table-tablespace: OSTORE_DATA
    index-tablespace: OSTORE_IDX
    oracle:
      grants: true                # R__ostore_grants.sql
      synonyms: true              # R__ostore_synonyms.sql
      synonym-type: PRIVATE       # ou PUBLIC
      schema-owner: OSTORE_OWNER
      app-user: OSTORE_APP
```

Privilèges à donner par le DBA :

| Compte | Privilèges |
|---|---|
| Propriétaire | `CREATE SESSION`, `CREATE TABLE`, `CREATE SEQUENCE` (colonnes d'identité), quota sur les tablespaces des tables, des index et sur son tablespace par défaut (table d'historique de Flyway) ; `CREATE ANY SYNONYM` pour des synonymes privés, `CREATE PUBLIC SYNONYM` et `DROP PUBLIC SYNONYM` pour des synonymes publics |
| Applicatif | `CREATE SESSION` seulement : le reste vient des grants du propriétaire (lecture et écriture des tables `OST_*`, lecture de `OST_SCHEMA_HISTORY`) |

- **Sans synonyme** : `grants: true`, `synonyms: false`, et le compte applicatif désigne le schéma du propriétaire à
  chaque connexion :
  `spring.datasource.hikari.connection-init-sql: ALTER SESSION SET CURRENT_SCHEMA=OSTORE_OWNER`.
- **Schéma appliqué à part** (`ostore.database.migrate=false`, sans `spring.flyway.user`) : l'application valide le
  schéma avec le compte applicatif, qui lit l'historique par son grant. Flyway travaille dans le schéma du
  propriétaire (`schema-owner`) ; si les droits et synonymes sont posés par le DBA sans les propriétés
  `ostore.database.oracle.*`, régler `spring.flyway.default-schema=OSTORE_OWNER`, faute de quoi Flyway, qui ne suit pas
  les synonymes publics, conclurait à un schéma vide.
- **Changer de type de synonyme** (`synonym-type`) laisse en place les synonymes précédents : les supprimer à la main.
- **`synonyms: true` sans `grants: true`** suppose que le DBA donne les droits lui-même : l'application ne les pose pas.
- Droits ou synonymes activés mais leurs scripts non appliqués : l'application refuse de démarrer en validation,
  en nommant `R__ostore_grants.sql` ou `R__ostore_synonyms.sql`.

## Plusieurs instances

Les jobs d'expiration et de purge sont sûrs en cluster : plusieurs instances partageant la même base ne traitent pas
deux fois le même élément. Elles doivent partager le même stockage de contenus : un volume partagé pour
`filesystem`, ou un backend `s3`. Régler `maximum-pool-size` de chaque instance pour que la somme reste sous la limite
de connexions de la base.

Les appels de l'API, porteurs d'un jeton, sont sans état. La console, elle, garde la session de l'administrateur en
mémoire, dans l'instance qui l'a connecté : avec la console activée et plusieurs instances, le répartiteur doit
renvoyer chaque navigateur vers la même instance (affinité de session, sur le cookie `JSESSIONID`). Sans affinité, la
connexion aboutit mais la session est aussitôt perdue ; la console l'indique au lieu de relancer la connexion.

## Sondes

Deux sondes, publiques (sans jeton ni connexion) et sans détail, sur le port de l'API
([ADR-0020](../adr/0020-health-probes.md)) :

| Sonde | Chemin | Répond `200` quand |
|---|---|---|
| Liveness | `/actuator/health/liveness` | le processus tourne |
| Readiness | `/actuator/health/readiness` | la base de données répond (le stockage des contenus n'est pas sondé) |

`/actuator/health` donne l'état global. La réponse est `{"status":"UP"}` (`503` et `DOWN` sinon) ; aucun autre
endpoint d'Actuator n'est exposé. L'image Docker déclare un `HEALTHCHECK` sur la readiness, et la composition
d'exemple en fait de même ; avec Kubernetes, pointer `livenessProbe` et `readinessProbe` sur ces chemins.

## Exploitation

| Sujet | À savoir |
|---|---|
| Arrêt | Un arrêt pendant un dépôt laisse un blob orphelin, purgé après `ostore.purge.orphan-delay` (24 h) |
| Fichiers volumineux | Flux de bout en bout, mémoire bornée ; `ostore.limits.max-object-size` borne la taille |
| Contenus supprimés | Retirés du stockage après `ostore.purge.delay`, de façon asynchrone ; la base fait foi |
| Spécification de l'API | `GET /v3/api-docs` |
