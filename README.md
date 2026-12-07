# OStore

[![CI](https://github.com/doriangrelu/ostore/actions/workflows/ci.yml/badge.svg)](https://github.com/doriangrelu/ostore/actions/workflows/ci.yml)
[![CodeQL](https://github.com/doriangrelu/ostore/actions/workflows/codeql.yml/badge.svg)](https://github.com/doriangrelu/ostore/actions/workflows/codeql.yml)
[![Docker](https://github.com/doriangrelu/ostore/actions/workflows/docker.yml/badge.svg)](https://github.com/doriangrelu/ostore/actions/workflows/docker.yml)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)

**Le stockage de fichiers qui ne garde que ce qui a été validé.**

OStore est un service de stockage d'objets open source avec une **API JSON** simple et un mécanisme de
**transactions** : un fichier est déposé *en attente* et n'est conservé que si un autre service valide la
transaction avant son expiration. Sinon, il est **entièrement supprimé**, métadonnées et contenu compris.

> ⚠️ **Projet en cours de construction, pas encore de version stable.** L'API est authentifiée par jeton OAuth2 et
> la console par connexion OIDC ([déploiement](docs/guide/deploiement.md#sécurité)).

## Le problème

Dans une architecture de micro-services, déposer un fichier et enregistrer l'information métier qui s'y rapporte
sont deux opérations sur deux systèmes. Il n'existe aucune transaction commune entre elles :

- le fichier est déposé, puis l'enregistrement métier échoue : **un fichier orphelin** reste à vie ;
- l'enregistrement métier réussit, puis le dépôt échoue : **une référence vers rien** ;
- on écrit alors des tâches de nettoyage, des états intermédiaires, des rattrapages, dans chaque service.

## La solution

OStore porte ce mécanisme une fois pour toutes. Le fichier est déposé en attente ; **le service qui détient la
vérité métier décide** de le conserver ou non.

```
 Service A (dépôt)              OStore                      Service B (métier)
        │                          │                               │
        │ PUT fichier + TTL ──────►│ objet PENDING                 │
        │◄──── id, transactionId ──│                               │
        │                          │                               │
        │── transactionId ─────────┼──────────────────────────────►│ enregistre le dossier
        │                          │◄──────── commit ──────────────│
        │                          │ objet ACTIF, visible          │
        │                                                          │
        │   Pas de commit avant l'échéance : tout est supprimé     │
```

| Issue | Effet |
|---|---|
| `commit` | Les objets deviennent actifs et visibles |
| `rollback` | Les objets en attente sont supprimés |
| Échéance dépassée | Idem, automatiquement : aucun nettoyage à écrire côté clients |

Le remplacement d'un fichier existant suit la même logique : l'ancien contenu reste servi tant que la
transaction n'est pas validée, aucune donnée n'est perdue en cas d'échec.

## Ce que fait OStore

- **Transactions** : dépôt en attente, validation, annulation, prolongation, expiration. Un seul fichier (TTL
  implicite en un en-tête) ou plusieurs fichiers dans une même transaction.
- **Une API JSON unique**, décrite par OpenAPI. Les sémantiques sont inspirées de S3 (buckets, objets, ETag,
  `Range`, pagination par jeton) sans en reprendre le protocole : pas de XML, pas de signature SigV4.
- **Objets désignés par leur identifiant** (UUID v7) : pas de chemin à inventer ni de collision de noms. Le nom
  reste libre, facultatif et sert au filtrage et au téléchargement.
- **Gros fichiers** : contenus transmis en flux de bout en bout, mémoire bornée, taille maximale configurable,
  multipart et copie natifs côté S3 ; envoi en parties parallèles et reprises à l'initiative du client
  ([guide](docs/guide/multipart.md)).
- **Stockage au choix** : système de fichiers ou S3 (AWS, MinIO, Ceph…), plusieurs instances en parallèle, une par
  bucket si besoin. Un nouveau backend s'ajoute en implémentant une SPI.
- **Métadonnées en base relationnelle** : **PostgreSQL** ou **Oracle**, schéma migré automatiquement.
- **Conçu pour la production** : jobs d'expiration et de purge sûrs en cluster, plusieurs instances sur une même
  base, virtual threads Java 25, contenus toujours servis en pièce jointe (jamais interprétés par un navigateur).
- **Console d'administration** web : buckets, objets, transactions, drivers (désactivée par défaut).
- **Un client sans effort** : le module `ostore-contract` publie les interfaces Java et les DTO, utilisables tels
  quels avec OpenFeign.

## En pratique

```bash
# Déposer un fichier en attente pendant 15 minutes
curl -X POST 'http://127.0.0.1:8080/api/v1/buckets/dossiers/objects?name=piece.pdf' \
  -H 'Content-Type: application/pdf' \
  -H 'X-OStore-Pending-Ttl: PT15M' \
  --data-binary @piece.pdf
# → {"id":"…","status":"PENDING","transactionId":"<txId>", …}

# Plus tard, le service métier valide : le fichier est conservé
curl -X POST http://127.0.0.1:8080/api/v1/transactions/<txId>/commit
# …ou ne fait rien : au bout de 15 minutes, il est supprimé.
```

## Cas d'usage

- **Pièces jointes d'un dossier** : le fichier n'existe durablement que si le dossier est enregistré.
- **Import ou formulaire en plusieurs étapes** : plusieurs fichiers déposés, tous validés ou tous abandonnés.
- **Dépôts abandonnés** : un utilisateur quitte son parcours, les fichiers disparaissent sans intervention.
- **Remplacement sûr d'un document** : la nouvelle version ne prend effet qu'à la validation.

## Démarrer

```bash
docker compose -f deploy/docker-compose.yml up -d     # OStore + PostgreSQL + Keycloak d'exemple
```

Console : <http://localhost:8080/console/> (utilisateur `admin`, mot de passe `admin`, valeurs de démonstration).
Appels de l'API avec un jeton : [Keycloak d'exemple](docs/guide/deploiement.md#keycloak-dexemple).

Schéma appliqué à part par un DBA : `java -jar ostore-server.jar render-sql --vendor oracle|postgresql` rend le SQL
des migrations (complet, ou incrémental avec `--from <version>`), puis l'application démarre avec
`ostore.database.migrate=false` ([déploiement](docs/guide/deploiement.md#appliquer-le-schéma-à-part)).

L'image est publiée dans le registre GitHub : `ghcr.io/doriangrelu/ostore`
([tags et déploiement](docs/guide/deploiement.md)). Suite : [démarrage rapide](docs/guide/demarrage.md).

Depuis la première release : `docker run ghcr.io/doriangrelu/ostore:<version>`, ou le jar exécutable (`java -jar
ostore-server-<version>.jar`), le SQL du schéma pour PostgreSQL et Oracle et le contrat OpenAPI, joints à chaque
[release GitHub](https://github.com/doriangrelu/ostore/releases) ([publication](docs/guide/releases.md)). Pas d'artefact Maven
pour l'instant.

## Avancement

| Jalon | État |
|---|---|
| Buckets, objets, drivers FileSystem et S3, gros fichiers | Fait |
| Transactions : dépôt en attente, commit, rollback, expiration, purge | Fait |
| Console d'administration | Fait |
| Réglages de stockage par bucket, drivers décrits | Fait |
| Authentification de l'API et de la console | Fait |
| Multipart à l'initiative du client | API et console faites (M6) |
| Exploitation : sondes, schéma appliqué à part (SQL rendu), Oracle à deux comptes et tablespaces | Fait (M7) |
| Première release publique | v0.1.0 en préparation (M8) |

Détail : [plan directeur](docs/PLAN.md) et [backlog](docs/TASKS.md).

## Construire

```bash
./mvnw -B verify
```

Prérequis : JDK 25 et Docker (tests d'intégration avec PostgreSQL et Oracle). Voir
[CONTRIBUTING.md](CONTRIBUTING.md).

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
