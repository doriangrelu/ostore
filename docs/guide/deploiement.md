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
| `1.2.3`, `1.2`, `1`, `latest` | Une release | Un tag Git `v1.2.3` (le tag majeur n'est pas publié pour `v0.x`) |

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
- Au démarrage, Flyway crée ou migre le schéma ; le compte JDBC doit donc pouvoir créer des objets de schéma.
- Les migrations peuvent aussi être **rendues en SQL** pour être appliquées à part, au lieu d'être exécutées par l'application
  ([ADR-0005](../adr/0005-database-migrations.md), jalon M7).
- Sauvegarder **la base et les contenus ensemble** : la base décrit ce que les contenus représentent.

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
