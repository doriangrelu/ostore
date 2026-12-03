# Utiliser l'API

Une seule API JSON, sous `/api/v1` ([ADR-0014](../adr/0014-json-api-only.md)) : pas de XML, pas de protocole S3.
Sa description OpenAPI est servie par chaque instance sur `/v3/api-docs`. Le module `ostore-contract` publie les
interfaces Java (annotations Spring MVC) et les DTO : un client Feign ou tout client généré s'en sert directement
([ADR-0003](../adr/0003-contract-module.md)).

> 🔐 Sécurité active par défaut : chaque appel présente un jeton OAuth2 (`Authorization: Bearer …`), sinon `401`
> ([ADR-0008](../adr/0008-api-authentication.md), [configuration](configuration.md)). Les exemples ci-dessous l'omettent.

## Principes

- **Les objets sont désignés par leur identifiant** (UUID v7, renvoyé au dépôt), jamais par un chemin :
  `/api/v1/objects/{id}`. Le nom est libre, facultatif et non unique ; il sert au filtrage et au téléchargement
  ([ADR-0015](../adr/0015-object-api.md)).
- **Les contenus transitent en flux** : jamais chargés en mémoire, quelle que soit leur taille. `Content-Length` est
  obligatoire au dépôt et vérifié.
- **Les dates sont en UTC** (ISO-8601), les durées en ISO-8601 (`PT15M`, `P1D`).
- **Les erreurs** suivent la RFC 9457 (`application/problem+json`) avec une propriété `code` stable.

## Droits

Sécurité active, chaque route exige un droit, tiré du jeton ([ADR-0008](../adr/0008-api-authentication.md) §3,
claim et valeurs dans la [configuration](configuration.md)). Les droits se cumulent : l'administration inclut
l'écriture, qui inclut la lecture. Droit manquant : `403 ACCESS_DENIED`.

| Droit | Routes |
|---|---|
| Lecture | `GET` / `HEAD` des buckets, des objets d'un bucket, d'un objet, de son contenu, des transactions |
| Écriture | dépôt, remplacement, copie et suppression d'objets ; ouverture, validation, annulation et prolongation de transactions |
| Administration | création et suppression de buckets, réglages de stockage ; drivers, stratégies de chemins, emplacement du blob d'un objet |

`GET /api/v1/me` renvoie le nom de l'appelant et ses droits reconnus (authentification seule) : pratique pour
vérifier un jeton. Sécurité coupée, l'appelant est `anonymous` et a tous les droits.

## Buckets

| Opération | Requête |
|---|---|
| Créer | `POST /api/v1/buckets` · `{"name":"factures","driver":"local"}` (`driver` et `storage` facultatifs) |
| Lister | `GET /api/v1/buckets` |
| Lire | `GET /api/v1/buckets/{name}` (driver, nombre d'objets, volume) |
| Réglages de stockage | `GET` / `PUT /api/v1/buckets/{name}/storage` |
| Supprimer | `DELETE /api/v1/buckets/{name}` (le bucket doit être vide : `BUCKET_NOT_EMPTY`) |

Un nom de bucket compte 3 à 63 caractères : minuscules, chiffres, points ou tirets.

Les **réglages de stockage** d'un bucket (stratégie de chemins, emplacement) se choisissent à la création ou se
modifient ensuite ; les blobs déjà écrits restent où ils sont
([ADR-0019](../adr/0019-bucket-storage-settings.md)).

Drivers et stratégies disponibles : `GET /api/v1/drivers` (jamais les identifiants), `GET /api/v1/drivers/{id}` et
`GET /api/v1/layouts`.

## Objets

| Opération | Requête |
|---|---|
| Déposer | `POST /api/v1/buckets/{bucket}/objects?name=…` : corps binaire, `Content-Length` obligatoire, `201` |
| Lister | `GET /api/v1/buckets/{bucket}/objects?namePrefix=…&limit=…&continuationToken=…` |
| Métadonnées | `GET /api/v1/objects/{id}` |
| Contenu | `GET /api/v1/objects/{id}/content` (en-tête `Range` accepté : `206`) |
| Remplacer | `PUT /api/v1/objects/{id}/content` : même identifiant, nouveau contenu |
| Copier | `POST /api/v1/objects/{id}/copy` |
| Supprimer | `DELETE /api/v1/objects/{id}` |

### En-têtes

| En-tête | Usage |
|---|---|
| `Content-Type` | Type du contenu, conservé et renvoyé (255 caractères au plus) |
| `X-OStore-Meta: nom=valeur` | Métadonnée utilisateur, **répétable** ; valeur encodée en pourcentage (UTF-8) |
| `X-OStore-Transaction-Id` | Rejoindre une transaction ouverte, ou lire la version qu'elle a en attente |
| `X-OStore-Pending-Ttl` | Créer une transaction pour ce seul dépôt (ex. `PT15M`) |
| `X-OStore-Resource-Id` | Renvoyé à la lecture du contenu : identifiant de l'objet |

Exemple, avec métadonnées :

```bash
curl -s -X POST 'http://127.0.0.1:8080/api/v1/buckets/factures/objects?name=facture-2026-001.pdf' \
  -H 'Content-Type: application/pdf' \
  -H 'X-OStore-Meta: client=ACME' \
  -H 'X-OStore-Meta: commentaire=Pay%C3%A9e' \
  --data-binary @facture-2026-001.pdf
```

### Pagination

La liste renvoie `nextContinuationToken` s'il reste des objets ; le renvoyer tel quel dans `continuationToken` pour la
page suivante. `limit` vaut 1 à 1000 (1000 par défaut).

### Lecture partielle

```bash
curl -s -H 'Range: bytes=0-1023' http://127.0.0.1:8080/api/v1/objects/<id>/content -o debut.bin
```

### Sécurité du contenu servi

Un contenu est **toujours** proposé en pièce jointe (`Content-Disposition: attachment`), avec
`X-Content-Type-Options: nosniff` et une CSP `sandbox` : un navigateur ne l'affiche jamais sur l'origine de l'API
([ADR-0015 §3](../adr/0015-object-api.md)).

### Taille maximale

Au-delà de `ostore.limits.max-object-size` (10 Go par défaut), le dépôt est refusé en `413` (`OBJECT_TOO_LARGE`)
**avant** d'être lu : sur un gros fichier, le serveur peut fermer la connexion, il vaut mieux vérifier la taille
côté client d'abord.

## Transactions

Voir [Transactions](transactions.md) : `POST /api/v1/transactions`, `commit`, `rollback`, `extend`, et les en-têtes
de dépôt en attente.

## Erreurs

Corps `application/problem+json` ; la propriété `code` est stable, le texte peut évoluer.

```json
{"type":"about:blank","title":"Not Found","status":404,"detail":"…","code":"BUCKET_NOT_FOUND"}
```

| Statut | Codes |
|---|---|
| 400 | `INVALID_BUCKET_NAME`, `INVALID_OBJECT_NAME`, `INVALID_METADATA`, `INVALID_CONTENT_TYPE`, `INVALID_TTL`, `CONFLICTING_TRANSACTION_HEADERS`, `INVALID_CONTINUATION_TOKEN`, `CONTENT_LENGTH_MISMATCH`, `UNKNOWN_STORAGE_DRIVER`, `INVALID_STORAGE_SETTINGS` |
| 404 | `BUCKET_NOT_FOUND`, `OBJECT_NOT_FOUND`, `TRANSACTION_NOT_FOUND`, `STORAGE_DRIVER_NOT_FOUND` |
| 409 | `BUCKET_ALREADY_EXISTS`, `BUCKET_NOT_EMPTY`, `CONCURRENT_UPDATE` (rejouable), `TRANSACTION_CLOSED` (propriété `transactionStatus`), `OBJECT_LOCKED` |
| 413 | `OBJECT_TOO_LARGE` |
| 416 | `RANGE_NOT_SATISFIABLE` |
| 500 | `STORAGE_ERROR`, `INTERNAL_ERROR` |

Liste de référence : `ErrorCode` dans `ostore-contract`.
