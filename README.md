# OStore

[![CI](https://github.com/doriangrelu/ostore/actions/workflows/ci.yml/badge.svg)](https://github.com/doriangrelu/ostore/actions/workflows/ci.yml)
[![CodeQL](https://github.com/doriangrelu/ostore/actions/workflows/codeql.yml/badge.svg)](https://github.com/doriangrelu/ostore/actions/workflows/codeql.yml)
[![Docker](https://github.com/doriangrelu/ostore/actions/workflows/docker.yml/badge.svg)](https://github.com/doriangrelu/ostore/actions/workflows/docker.yml)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)

Stockage d'objets avec une **API JSON** et des **transactions** : un fichier peut être déposé en attente et
n'est conservé que si un autre service valide la transaction avant son expiration. Sinon il est
entièrement supprimé.

> ⚠️ **Projet en cours de construction, pas encore de version stable.** L'API et la console ne sont **pas
> authentifiées** avant le jalon M5 : ne pas exposer OStore hors d'un réseau de confiance
> ([déploiement](docs/guide/deploiement.md#sécurité)).

- Java 25 · Spring Boot 4 · virtual threads
- **Une API JSON** décrite par OpenAPI, sémantiques inspirées de S3 (buckets, objets, ETag, `Range`)
- **Transactions** : dépôt en attente, validation, annulation, expiration
- Objets désignés par leur identifiant, contenus transmis **en flux** (gros fichiers, mémoire bornée)
- Stockage : système de fichiers ou S3 (drivers extensibles) ; métadonnées : PostgreSQL ou Oracle
- Console d'administration web (désactivée par défaut)

## Démarrer

```bash
docker compose -f deploy/docker-compose.yml up -d     # OStore + PostgreSQL sur http://127.0.0.1:8080

curl -X POST http://127.0.0.1:8080/api/v1/buckets \
  -H 'Content-Type: application/json' -d '{"name":"demo"}'
```

L'image est publiée dans le registre GitHub : `ghcr.io/doriangrelu/ostore`
([tags et déploiement](docs/guide/deploiement.md)). Suite : [démarrage rapide](docs/guide/demarrage.md).

## Construire

```bash
./mvnw -B verify
```

Prérequis : JDK 25 et Docker (tests d'intégration). Voir [CONTRIBUTING.md](CONTRIBUTING.md).

## Documentation

| | |
|---|---|
| **Utiliser** | [Guide](docs/guide/README.md) · [Démarrage](docs/guide/demarrage.md) · [API](docs/guide/api.md) · [Transactions](docs/guide/transactions.md) |
| **Exploiter** | [Configuration](docs/guide/configuration.md) · [Déploiement](docs/guide/deploiement.md) · [Console](docs/console.md) |
| **Comprendre** | [Plan directeur](docs/PLAN.md) · [Décisions d'architecture](docs/adr/README.md) · [Backlog](docs/TASKS.md) |
| **Contribuer** | [CONTRIBUTING.md](CONTRIBUTING.md) · conventions : [code](docs/conventions/code.md) · [base de données](docs/conventions/database.md) · [méthode](docs/conventions/workflow.md) · [CI](docs/conventions/ci.md) |
| **Sécurité** | [SECURITY.md](SECURITY.md) |

## Licence

[Apache License 2.0](LICENSE)
