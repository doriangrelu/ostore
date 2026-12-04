# Envoi en plusieurs parties

Pour un très gros fichier, le client peut le **découper**, envoyer les parties **en parallèle**, **reprendre** celles
qui ont échoué, puis **finaliser** : OStore assemble les parties en un seul contenu, celui d'un objet ordinaire.
C'est une option du client : le dépôt simple (`POST /objects`) reste possible, en flux, pour n'importe quelle taille.
Décision : [ADR-0010](../adr/0010-multipart-upload.md).

Un objet envoyé en parties se lit, se copie, se migre et se supprime comme tout autre ; seul son ETag diffère
([ETag](#etag-de-lobjet-assemblé)).

## Déroulé

```bash
API=http://127.0.0.1:8080/api/v1

# 1. Démarrer : nouvel objet dans un bucket (nom, type et métadonnées facultatifs)
curl -s -X POST $API/buckets/demo/uploads \
  -H 'Content-Type: application/json' \
  -d '{"name":"film.mp4","contentType":"video/mp4","metadata":{"origine":"camera"}}'
# → 201 {"uploadId":"<uploadId>","objectId":"<id>","transactionId":"<txId>","expiresAt":"…",
#        "minPartSize":5242880,"status":"OPEN","parts":[]}

# 2. Envoyer les parties, dans n'importe quel ordre et en parallèle (Content-Length obligatoire)
split -b 16M film.mp4 partie_        # parties de 16 Mio : partie_aa = n° 1, partie_ab = n° 2…
curl -s -X PUT $API/uploads/<uploadId>/parts/1 --data-binary @partie_aa
# → 200 {"partNumber":1,"size":16777216,"etag":"<md5 hexadécimal de la partie>"}

# 3. Reprise : lister les parties reçues, n'envoyer que les manquantes
curl -s $API/uploads/<uploadId>

# 4. Finaliser : la liste ordonnée des parties retenues, avec l'ETag reçu à l'envoi
curl -s -X POST $API/uploads/<uploadId>/complete \
  -H 'Content-Type: application/json' \
  -d '{"parts":[{"partNumber":1,"etag":"…"},{"partNumber":2,"etag":"…"}]}'
# → 201 ObjectResponse (id, taille, ETag « …-N », statut)

# Ou abandonner à la place (idempotent)
curl -s -X DELETE $API/uploads/<uploadId>
# → 204
```

Pour **remplacer le contenu d'un objet existant** plutôt qu'en créer un : `POST /api/v1/objects/{id}/uploads`, avec
le même corps et les mêmes en-têtes ; le reste du déroulé est identique. Un nom omis garde le nom actuel ; les
métadonnées sont remplacées.

| Opération | Route | Succès |
|---|---|---|
| Démarrer (nouvel objet) | `POST /api/v1/buckets/{bucket}/uploads` | `201` |
| Démarrer (remplacement) | `POST /api/v1/objects/{id}/uploads` | `201` |
| Envoyer une partie | `PUT /api/v1/uploads/{uploadId}/parts/{partNumber}` | `200` |
| Lister l'envoi et ses parties | `GET /api/v1/uploads/{uploadId}` | `200` |
| Finaliser | `POST /api/v1/uploads/{uploadId}/complete` | `201` |
| Abandonner | `DELETE /api/v1/uploads/{uploadId}` | `204` |

Toutes demandent le droit d'écriture, sécurité active. L'objet est enregistré **dès le démarrage**, en attente
(`PENDING`) : son identifiant (`objectId`) est connu tout de suite, mais il n'a pas de contenu avant la finalisation.

## Règles

- Parties numérotées de **1 à 10 000** (`INVALID_PART_NUMBER`, `400`, sinon). Renvoyer un numéro **remplace** la partie.
- Chaque partie de la liste finale, sauf la dernière, fait au moins `ostore.multipart.min-part-size`
  (5 Mio par défaut) : sinon `PART_TOO_SMALL` (`400`).
- La liste finale est strictement croissante, sans doublon, et cite chaque numéro avec l'ETag reçu : sinon
  `INVALID_PART_LIST` (`400`). Les parties reçues mais non listées sont supprimées.
- Taille : chaque partie, puis la somme des parties, ne dépasse pas `ostore.limits.max-object-size` : sinon
  `OBJECT_TOO_LARGE` (`413`). Une partie qui ferait dépasser la somme est refusée **avant** d'être lue.
- Un envoi finalisé, abandonné, ou dont la transaction est close ou expirée n'accepte plus de partie ni de
  finalisation : `UPLOAD_CLOSED` (`409`). L'abandon reste idempotent : abandonner à nouveau répond `204` ; seul un
  envoi finalisé le refuse (`UPLOAD_CLOSED`). Un envoi inconnu : `UPLOAD_NOT_FOUND` (`404`).
- La liste finale compte au plus 10 000 parties, sans élément nul : sinon `400` (erreur de validation).
- Multipart désactivé (`ostore.multipart.enabled=false`) : `MULTIPART_DISABLED` (`501`) sur toutes ces routes.

## Transactions

L'envoi suit les règles des [transactions](transactions.md) et se rattache à l'une d'elles dès le démarrage. Les appels
suivants n'ont besoin que de `uploadId` : l'envoi connaît sa transaction.

| Au démarrage | Transaction | Après `complete` |
|---|---|---|
| Aucun en-tête | Interne, de durée `ostore.multipart.default-ttl` (24 h) | L'objet est **actif** et la transaction validée d'office, comme un dépôt simple |
| `X-OStore-Pending-Ttl: PT2H` | Implicite, de cette durée | L'objet attend le `commit` du client |
| `X-OStore-Transaction-Id: <txId>` | Celle du client | L'objet attend le `commit` du client |

Les deux en-têtes ensemble sont refusés (`CONFLICTING_TRANSACTION_HEADERS`, `400`).

- **Pas de prolongation automatique.** Il faut finaliser avant `expiresAt` (donné au démarrage). Avec une transaction
  du client ou `Pending-Ttl`, le client peut la prolonger (`/extend`) ; sans en-tête, la durée est celle de
  `default-ttl`.
- **Un envoi ouvert bloque le `commit`** de sa transaction : `UPLOAD_IN_PROGRESS` (`409`), la transaction reste
  ouverte. Finaliser ou abandonner d'abord.
- **`rollback` ou expiration** de la transaction : les envois ouverts sont abandonnés, leurs parties supprimées.
- **Abandon (`DELETE`)** :
  - sans en-tête, l'envoi a sa transaction interne : elle est **annulée** ;
  - avec `Pending-Ttl` ou dans une transaction du client (`Transaction-Id`), seul l'objet (ou le remplacement) en
    attente créé par l'envoi est retiré, et la transaction **reste ouverte** : le client la connaît et a pu y écrire
    autre chose ; à lui de la valider ou de l'annuler. Un contenu déjà en attente dans cette transaction pour le même
    objet, avant l'envoi, est supprimé avec lui et **n'est pas restitué**.
  - l'abandon d'un remplacement laisse l'objet tel qu'il était : contenu, ETag et statut actifs inchangés.
- **Remplacement** : dès le démarrage, la version en attente **verrouille** l'objet
  ([ADR-0016](../adr/0016-transaction-api.md)). Un autre remplacement est refusé (`OBJECT_LOCKED`, `409`). Jusqu'à la
  finalisation, une lecture sans en-tête sert encore le contenu actuel ; lire ou copier la
  version en attente (avec l'en-tête de la transaction) donne `UPLOAD_IN_PROGRESS` (`409`).

## ETag de l'objet assemblé

L'ETag d'un objet envoyé en parties est `md5(concaténation des MD5 binaires des parties)-N` (`N` : nombre de parties),
la convention de S3. **Ce n'est pas le MD5 du contenu.** Il est calculé sans relire le contenu assemblé ; la taille est
la somme des parties.

Une copie garde cet ETag. Pour un tel objet, la copie en flux (entre deux drivers) et la migration de stockage
vérifient la **taille** seulement, faute de MD5 du contenu à comparer.

## Finalisation : synchrone

`complete` répond une fois l'assemblage fini ; il n'y a pas de tâche de fond à interroger.

- Si le driver sait assembler (système de fichiers : concaténation sur place ; S3 : copie des parties côté S3, sans
  transit par OStore), c'est rapide.
- Sinon, OStore relit et réécrit les parties en flux : pour **10 Gio, comptez une minute ou plus**.

Réglez en conséquence les délais des clients et des intermédiaires (proxy, passerelle, répartiteur de charge) : un
délai de lecture plus court coupe la connexion alors que l'assemblage continue. Après une coupure, relire
`GET /api/v1/uploads/{uploadId}` : `COMPLETED` dit que l'objet est en place.

## Limites

- **Démarrage dans une transaction du client** (`X-OStore-Transaction-Id`) : OStore crée l'objet en attente, puis
  enregistre l'envoi. Un arrêt du serveur entre les deux peut laisser dans la transaction un objet en attente
  **vide**, sans envoi ; si le client valide alors la transaction, cet objet vide devient actif. Le risque est étroit
  mais pas supprimé : ne valider la transaction qu'après avoir reçu la réponse de chaque démarrage et finalisé
  chaque envoi.
- La console envoie en parties à partir de 100 Mio ([console](../console.md)) ; en dessous, en un seul flux.
- Pas de lecture d'un envoi non finalisé, ni d'URL signées vers le backend de stockage.
- Les parties reçues occupent le stockage jusqu'à la finalisation, l'abandon ou l'expiration de la transaction.
- Les envois clos (finalisés ou abandonnés) restent en base (`OST_UPLOAD`), sans purge ni durée de rétention, comme
  les transactions closes ; leurs parties, elles, sont supprimées.
