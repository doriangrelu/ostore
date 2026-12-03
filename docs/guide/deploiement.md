# Déploiement

## Sécurité

> 🔐 **L'API est authentifiée par jeton OAuth2**, JWT ou opaque ([ADR-0008](../adr/0008-api-authentication.md)) :
> sécurité active par défaut, OStore écoute alors sur toutes les interfaces. Réglages : [configuration](configuration.md).
> La connexion à la console arrive avec T5.4 : d'ici là, ne l'activer que sécurité coupée, en local.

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

[`deploy/docker-compose.yml`](../../deploy/docker-compose.yml) : OStore, PostgreSQL 18, un volume pour la base et un
pour les contenus, ports liés à `127.0.0.1`.

```bash
docker compose -f deploy/docker-compose.yml up -d
docker compose -f deploy/docker-compose.yml logs -f ostore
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

## Exploitation

| Sujet | À savoir |
|---|---|
| Arrêt | Un arrêt pendant un dépôt laisse un blob orphelin, purgé après `ostore.purge.orphan-delay` (24 h) |
| Fichiers volumineux | Flux de bout en bout, mémoire bornée ; `ostore.limits.max-object-size` borne la taille |
| Contenus supprimés | Retirés du stockage après `ostore.purge.delay`, de façon asynchrone ; la base fait foi |
| Spécification de l'API | `GET /v3/api-docs` |
