# Démarrage rapide

> 🔐 La sécurité est **active par défaut** : sans émetteur de jetons configuré, OStore refuse de démarrer
> ([ADR-0008](../adr/0008-api-authentication.md), [configuration](configuration.md)). Docker Compose fournit un
> Keycloak d'exemple ; les autres exemples de cette page la coupent (`OSTORE_SECURITY_ENABLED=false`) pour un essai
> local : ne jamais exposer OStore ainsi, voir [Déploiement](deploiement.md#sécurité).

## Avec Docker Compose (le plus rapide)

Le fichier [`deploy/docker-compose.yml`](../../deploy/docker-compose.yml) lance OStore sécurisé, avec PostgreSQL, un
Keycloak d'exemple et un volume pour les contenus :

```bash
docker compose -f deploy/docker-compose.yml up -d
```

OStore répond alors sur `http://127.0.0.1:8080`, une fois Keycloak prêt (une minute environ au premier lancement). Le
premier démarrage crée le schéma de la base (Flyway).

- Console : <http://localhost:8080/console/>, avec l'utilisateur `admin` (mot de passe `admin`) ou `reader`
  (`reader`, lecture seule).
- API : un jeton du client `demo-app` (secret `demo-app-secret`), voir
  [Keycloak d'exemple](deploiement.md#keycloak-dexemple).

Valeurs de démonstration, à changer pour tout autre usage qu'un essai local.

## Avec l'image seule

Il faut une base PostgreSQL (ou Oracle) accessible :

```bash
docker run --rm -p 127.0.0.1:8080:8080 \
  -e SPRING_DATASOURCE_URL=jdbc:postgresql://host.docker.internal:5432/ostore \
  -e SPRING_DATASOURCE_USERNAME=ostore \
  -e SPRING_DATASOURCE_PASSWORD=ostore \
  -e OSTORE_SECURITY_ENABLED=false \
  -v ostore-data:/app/data \
  ghcr.io/doriangrelu/ostore:edge
```

## Depuis les sources

Prérequis : JDK 25 et Docker (pour les tests d'intégration). Maven n'est pas à installer : le dépôt fournit son
wrapper.

```bash
./mvnw -B verify                              # build complet et tests
./mvnw -B spring-boot:run -pl ostore-server -Dspring-boot.run.arguments=--ostore.security.enabled=false
                                              # lancement local sans sécurité (base à configurer, voir ci-dessous)
```

Le serveur a besoin d'une base : renseigner `spring.datasource.*` (voir [Configuration](configuration.md#base-de-données)),
par exemple avec les variables d'environnement `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME` et
`SPRING_DATASOURCE_PASSWORD`.

## Premier dépôt de fichier

Sécurité coupée. Avec Docker Compose, chaque appel porte un jeton (`-H "Authorization: Bearer …"`) : celui de
`demo-admin` pour créer le bucket, celui de `demo-app` pour le reste ; les obtenir comme indiqué dans
[Keycloak d'exemple](deploiement.md#keycloak-dexemple).

```bash
# 1. Créer un bucket
curl -s -X POST http://127.0.0.1:8080/api/v1/buckets \
  -H 'Content-Type: application/json' \
  -d '{"name":"demo"}'

# 2. Déposer un fichier (le serveur renvoie son identifiant « id »)
curl -s -X POST 'http://127.0.0.1:8080/api/v1/buckets/demo/objects?name=bonjour.txt' \
  -H 'Content-Type: text/plain' \
  --data-binary @bonjour.txt

# 3. Le relire (remplacer <id> par l'identifiant reçu)
curl -s -OJ http://127.0.0.1:8080/api/v1/objects/<id>/content
```

Suite : [Utiliser l'API](api.md) et [Transactions](transactions.md).

## Activer la console

Docker Compose l'active, avec sa connexion. Avec l'image seule :

```bash
docker run … -e OSTORE_CONSOLE_ENABLED=true …
```

La console est servie sur `http://127.0.0.1:8080/console/` ; sécurité active, elle demande aussi le client OIDC de la
console ([détails](../console.md)).
