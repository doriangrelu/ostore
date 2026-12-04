# Envoi en plusieurs parties (M6) — conception

## Intention

Les fichiers de plusieurs Go sont une exigence forte (ADR-0003). L'envoi simple est en flux, mais une coupure oblige
à tout renvoyer, et il ne se parallélise pas. Le multipart (ADR-0010) permet à un client de **découper** un fichier,
d'en envoyer les parties **en parallèle** et de **reprendre** après une coupure, puis de finaliser. Il reste une option
du client, jamais un passage obligé.

Décisions de l'utilisateur (2026-12-04, formulaires) :

- à la finalisation, les parties sont **assemblées en un seul blob**, par le driver s'il sait le faire, sinon par le
  serveur en flux (révise ADR-0010, qui prévoyait un objet composite) ;
- un envoi crée un nouvel objet, ou **remplace** le contenu d'un objet existant désigné par son `id` ;
- la **console** envoie elle-même en plusieurs parties au-delà d'un seuil (parallèle, progression, reprise) ;
- finalisation **synchrone** ;
- sans en-tête de transaction, l'objet est **actif dès la finalisation**, comme un dépôt simple ;
- l'objet (ou le remplacement en attente) est **enregistré au démarrage** de l'envoi, avec les règles de verrou
  d'ADR-0016 ;
- un envoi en transaction implicite a son **propre TTL**, borné par `max-ttl`, sans prolongation automatique ;
- preuve de charge : un **TI parallèle à mémoire bornée**, sans outil de charge.

- **Objectifs :** envoi découpé, parallèle et repris par l'API et la console ; lecture complète et par `Range` d'un
  objet ainsi créé, identique à celle d'un objet déposé en une fois.
- **Non-objectifs :** objet composite (lecture par parties) ; reprise de la console après rechargement de la page ;
  multipart natif exposé au client (presigned URLs) ; outil de charge dédié.
- **Anti-objectifs :** qu'un objet multipart se distingue d'un autre pour la copie, la migration de stockage, le détail
  du stockage, la purge ou le remplacement ; qu'un envoi abandonné laisse des blobs ou des lignes sans fin ; qu'une
  partie ou l'assemblage charge le contenu en mémoire.

## Approches (assemblage)

| Approche | + | − |
|---|---|---|
| **Assemblé, natif si possible** (retenue) | Objet mono-blob : le reste du produit ne change pas ; S3 assemble sans transit (`UploadPartCopy`) | Nouvelle méthode facultative de la SPI ; recopie quand le driver ne sait pas |
| Composite (ADR-0010 initial) | Aucune recopie | Deux formes de contenu à gérer partout (copie, migration, détail, purge, remplacement), table lue à chaque lecture |
| Assemblé, toujours en flux | Aucune évolution de la SPI | 10 Gio relus et réécrits à chaque finalisation, même sur S3 |

Finalisation synchrone retenue plutôt qu'asynchrone (202 + état + job) : plus simple pour le client et la console ;
la durée d'un assemblage en recopie (une minute ou plus pour 10 Gio) est documentée.

## Conception

### API (sous `/api/v1`, ADR-0010 révisé)

| Opération | Requête | Réponse |
|---|---|---|
| Démarrer | `POST /buckets/{bucket}/uploads` — JSON : `name`, `contentType`, `metadata` (facultatifs) ; ou `POST /objects/{id}/uploads` pour remplacer | `201` : `uploadId`, `objectId`, `transactionId`, `expiresAt`, taille minimale d'une partie |
| Envoyer une partie | `PUT /uploads/{uploadId}/parts/{partNumber}` — corps binaire en flux, `Content-Length` obligatoire | `200` : numéro, taille, ETag (MD5 hexadécimal) |
| Lister les parties | `GET /uploads/{uploadId}` | état de l'envoi et parties reçues, par numéro |
| Finaliser | `POST /uploads/{uploadId}/complete` — JSON : liste ordonnée `{partNumber, etag}` | `200`/`201` : `ObjectResponse` |
| Abandonner | `DELETE /uploads/{uploadId}` | `204` |

- Transaction, au démarrage, avec les en-têtes existants des écritures (ADR-0016) :
  - **sans en-tête** : transaction interne de TTL `ostore.multipart.default-ttl` (24 h), **validée d'office par la
    finalisation** : `complete` renvoie l'objet `ACTIVE`, comme un dépôt simple. C'est le mode de la console ;
  - `X-OStore-Pending-Ttl` : transaction implicite de ce TTL ; après `complete`, l'objet attend le commit du client ;
  - `X-OStore-Transaction-Id` : l'envoi rejoint la transaction ; l'objet attend son commit.
  Les appels suivants n'ont besoin que de l'`uploadId` : l'envoi connaît sa transaction.
- Durée : `ostore.multipart.default-ttl` est vérifié au démarrage de l'application (`≤ ostore.transactions.max-ttl`).
  Pas de prolongation automatique ; dans une transaction explicite ou `Pending-Ttl`, le client prolonge (`/extend`)
  comme aujourd'hui.
- Enregistrement **au démarrage** de l'envoi : l'objet `PENDING` (création) ou la version en attente (remplacement)
  est enregistré tout de suite, et l'`objectId` existe dès la réponse. Les règles d'ADR-0016 s'appliquent dès ce
  moment : un remplacement verrouille l'objet visé (`409 OBJECT_LOCKED` au démarrage, avant tout envoi de partie,
  si un autre remplacement est en attente ; remplacement et suppression hors de la transaction refusés jusqu'à la
  fin) ; une cible `PENDING` n'est remplaçable que dans sa propre transaction. Avant la finalisation, l'objet n'a
  pas de contenu : lire son contenu ou le copier est refusé (`409`, code à fixer au plan) ; il n'apparaît pas dans
  les listes hors de sa transaction, comme tout objet `PENDING`.
- Droits : écriture (comme dépôt et remplacement). Acteurs tracés par la transaction (T5.6).
- Désactivé (`ostore.multipart.enabled=false`) : `501 MULTIPART_DISABLED`.

### Règles

- Parties numérotées de 1 à 10 000 ; chacune ≥ `ostore.multipart.min-part-size` (5 Mio) sauf la dernière de la liste
  finale ; renvoyer un numéro remplace la partie (l'ancienne part en purge).
- Taille : chaque partie, puis la somme des parties retenues, bornées par `ostore.limits.max-object-size` (`413
  OBJECT_TOO_LARGE`) ; une partie qui ferait dépasser la somme déjà reçue est refusée avant écriture.
- Finalisation : la liste doit être croissante, sans doublon, chaque numéro reçu avec cet ETag ; sinon `400` avec un
  code dédié (`INVALID_PART_LIST`, `PART_TOO_SMALL`). Les parties reçues mais non listées partent en purge.
- ETag de l'objet : `md5(concaténation des MD5 binaires des parties)-N` (convention S3, ADR-0010), sans relecture du
  contenu assemblé ; la taille est la somme des parties.
- Un envoi finalisé, abandonné ou dont la transaction est close ou expirée n'accepte plus rien (`409` ou `404`, codes
  à fixer au plan) ; sa transaction close, ses parties partent en purge.

### SPI des drivers (évolution compatible, ADR-0007 et ADR-0018)

- `default boolean compose(List<BlobPath> parts, BlobPath target)` : renvoie `false` (pas d'assemblage natif).
  Le serveur se rabat alors sur une écriture en flux des parties enchaînées (`write` d'une séquence de `read`).
- FileSystem : concaténation par canal (`FileChannel.transferTo`) dans un fichier temporaire, puis déplacement
  atomique, comme l'écriture.
- S3 : `CreateMultipartUpload` + `UploadPartCopy` par partie (+ `CompleteMultipartUpload`), abandon en cas d'échec
  (ADR-0018 §2). Les contraintes S3 (5 Mio minimum sauf la dernière, 10 000 parties, 5 Gio par partie copiée) sont
  respectées par les règles ci-dessus ; une partie de plus de 5 Gio est copiée par plages.
- Kit de conformité : si un driver annonce l'assemblage, le contenu assemblé est identique et les parties intactes.

### Serveur

- Domaine : un agrégat `Upload` (id, objet visé, création ou remplacement, transaction, état `OPEN`/`COMPLETED`/
  `ABORTED`, parties `{numéro, taille, md5, blob}`), règles de liste et de taille dans le domaine.
- Persistance : `OST_UPLOAD` et `OST_UPLOAD_PART` (PostgreSQL et Oracle, migrations `V1_8_0_*`), index sur la
  transaction ; chaque partie est un blob ordinaire écrit par `BlobWriter` (intention de purge avant écriture).
- Démarrage : dans une unité de travail, transaction (interne, implicite ou rejointe), objet `PENDING` ou version en
  attente sans contenu, envoi `OPEN`.
- Finalisation : vérification de la liste, assemblage **hors de tout verrou de base** dans un blob neuf (intention de
  purge avant), puis, dans une unité de travail : contenu de l'objet en attente renseigné, envoi `COMPLETED`, purge
  des blobs des parties planifiée ; en mode sans en-tête, validation de la transaction interne dans la foulée.
- Transaction validée avec un envoi encore `OPEN` : refusée (`409`, code à fixer au plan), l'objet n'ayant pas de
  contenu. Annulée ou expirée : l'objet en attente est supprimé comme tout objet `PENDING`, l'envoi `ABORTED` et ses
  parties purgées (pas de nouveau job). Abandonner (`DELETE`) annule de même l'objet en attente ; la transaction
  interne d'un envoi sans en-tête est alors annulée.

### Console

- Au-delà de `multipartThreshold` (exposé par la configuration de la console, 100 Mio par défaut), dépôt et
  remplacement passent par le multipart : parties de taille fixe (16 Mio par défaut, au-dessus du minimum), 4 envois
  en parallèle, barre de progression, nouvelle tentative automatique d'une partie en échec (3 fois), puis bouton
  « Reprendre » qui relit les parties reçues et n'envoie que les manquantes. Annuler abandonne l'envoi.
- Multipart désactivé : envoi simple, comme aujourd'hui.

### Tests (ADR-0011)

- `MultipartScenarios` (PostgreSQL, Oracle ; FileSystem et S3) : démarrer, parties en désordre et en parallèle,
  une partie renvoyée, lister, finaliser, lire en entier et par `Range` ; remplacement en attente puis validé ;
  abandon et expiration → parties purgées ; listes invalides, partie trop petite, somme trop grande ; désactivé → 501.
- Charge légère : un TI envoie plusieurs centaines de Mio en parties parallèles avec un tas réduit, relit à l'identique.
- Kit de conformité étendu à `compose` ; test du driver S3 sur S3Mock.
- Console : tests unitaires du découpage et de la reprise ; vérification dans le navigateur.

### Doc

ADR-0010 révisé (assemblage, M6, endpoints) ; ADR-0007/0018 (méthode `compose`) ; guide « Envoi en plusieurs
parties » (`docs/guide/`), configuration, console ; PLAN.md (M6, modèle de données) ; TASKS.md (tâches M6).

## Laissé au réalisateur

Noms exacts des classes, codes d'erreur précis des cas d'envoi clos, découpage en tâches, valeurs par défaut de la
console si l'essai en montre de meilleures.
