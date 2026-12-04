# Transactions

Une transaction permet de **déposer un fichier sans encore l'engager** : il reste en attente jusqu'à ce qu'un autre
service le valide. Sans validation avant l'échéance, tout est supprimé (métadonnées et contenu physique).
Décisions : [ADR-0006](../adr/0006-transaction-model.md), [ADR-0016](../adr/0016-transaction-api.md).

## Cas d'usage typique

Un service A reçoit un fichier d'un utilisateur et le dépose en attente. Un service B, une fois le dossier métier
enregistré, valide la transaction. Si le dossier n'est jamais enregistré, le fichier disparaît seul.

## États

```
          open                      commit
 client ───────► OPEN ───────────────────► COMMITTED
                  │  │
                  │  └─ rollback ───────► ROLLED_BACK ─┐
                  │ échéance dépassée                  ├─► purge des métadonnées et des contenus
                  └─────────────────────► EXPIRED ─────┘
```

| Statut | Effet sur les objets de la transaction |
|---|---|
| `OPEN` | Objets `PENDING` : absents des listes, lisibles par leur identifiant |
| `COMMITTED` | Objets actifs : visibles dans les listes |
| `ROLLED_BACK`, `EXPIRED` | Objets supprimés ; un objet remplacé retrouve son contenu antérieur |

`commit` et `rollback` sont **idempotents**.

## Deux façons de s'en servir

### Transaction explicite : plusieurs fichiers

```bash
# Ouvrir (ttl et reference sont facultatifs ; référence libre du client)
curl -s -X POST http://127.0.0.1:8080/api/v1/transactions \
  -H 'Content-Type: application/json' \
  -d '{"ttl":"PT30M","reference":"dossier-42"}'
# → {"id":"<txId>","status":"OPEN","expiresAt":"…", …}

# Déposer dans la transaction : en-tête X-OStore-Transaction-Id
curl -s -X POST 'http://127.0.0.1:8080/api/v1/buckets/demo/objects?name=a.pdf' \
  -H 'X-OStore-Transaction-Id: <txId>' \
  -H 'Content-Type: application/pdf' --data-binary @a.pdf

# Valider (ou annuler : /rollback)
curl -s -X POST http://127.0.0.1:8080/api/v1/transactions/<txId>/commit
```

Une transaction est partagée : n'importe quel appelant qui a le droit d'écriture peut y déposer, la valider,
l'annuler ou la prolonger, par exemple un service qui dépose les pièces et un autre qui valide le dossier. Sécurité
active, la réponse dit qui l'a ouverte, close et prolongée en dernier (`openedBy`, `closedBy`, `lastExtendedBy` :
sujet du jeton et nom lisible), pour savoir qui a fait quoi, jamais pour refuser.

### Transaction implicite : un seul fichier

L'en-tête `X-OStore-Pending-Ttl` crée la transaction à la volée, pour ce seul dépôt :

```bash
curl -s -X POST 'http://127.0.0.1:8080/api/v1/buckets/demo/objects?name=a.pdf' \
  -H 'X-OStore-Pending-Ttl: PT15M' \
  -H 'Content-Type: application/pdf' --data-binary @a.pdf
```

La réponse porte l'identifiant de la transaction (`transactionId`) : c'est lui que le service validateur utilisera.
Les deux en-têtes sont **incompatibles** entre eux (`CONFLICTING_TRANSACTION_HEADERS`).

## Remplacer ou copier dans une transaction

Création, copie **et remplacement** acceptent les mêmes en-têtes. Un remplacement en transaction ne change
rien tant qu'il n'est pas validé : l'ancien contenu reste servi, le commit bascule atomiquement, le rollback ou
l'expiration supprime seulement la version en attente. Un objet engagé dans une transaction ne peut être remplacé,
supprimé ni copié que **dans cette transaction** (`OBJECT_LOCKED` sinon).

## Durées de vie

| Réglage | Défaut | Rôle |
|---|---|---|
| `ostore.transactions.default-ttl` | `PT15M` | Durée si le client n'en précise pas |
| `ostore.transactions.max-ttl` | `P1D` | Maximum, prolongations comprises (`INVALID_TTL` au-delà) |

Prolonger : `POST /api/v1/transactions/{id}/extend` avec `{"ttl":"PT1H"}` (durée à partir de maintenant, dans la
limite du maximum).

## Lire un objet en attente

Un objet `PENDING` se lit par son identifiant ; pour lire la version en attente d'une transaction (remplacement),
envoyer aussi `X-OStore-Transaction-Id`.

## Consulter

- `GET /api/v1/transactions` : liste, filtrable par statut, référence et échéance ;
- `GET /api/v1/transactions/{id}` : détail ;
- `GET /api/v1/transactions/{id}/objects` : objets de la transaction.

Une erreur ne cite jamais l'identifiant d'une transaction.
