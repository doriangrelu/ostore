# ADR-0010 — Upload multipart en v1

- Statut : **Accepté** (validé par l'utilisateur le 2026-09-25 : multipart en v1, **non systématique**).
  Révisé par ADR-0014 : les opérations sont des endpoints JSON du contrat, et non plus le protocole S3.
  Révisé le 2026-12-04 : assemblage des parties en un seul blob à la finalisation, remplacement par envoi, jalon M6
  (décision de l'utilisateur).

## Contexte
Les gros fichiers (plusieurs Go) sont une exigence forte (ADR-0003). Un envoi en une seule requête
reste possible et streamé, mais il ne peut pas être repris après une coupure ni parallélisé.
Le multipart découpe l'envoi en parties indépendantes, qu'on peut reprendre et paralléliser.

## Décision
- Le multipart est une **option à l'initiative du client**, jamais un passage obligé. Un objet envoyé en parties est,
  une fois finalisé, un objet **mono-blob** comme tout autre : le reste du produit (lecture, `Range`, copie, migration
  de stockage, détail du stockage, purge, remplacement) n'a qu'une forme de contenu à gérer. Il n'y a pas d'objet
  composite.
- Activable par configuration : `ostore.multipart.enabled` (`true` par défaut). Désactivé, les
  endpoints répondent `501` avec le code `MULTIPART_DISABLED`.
- Livraison au jalon **M6**.
- Un envoi crée un **nouvel objet** ou **remplace le contenu** d'un objet existant désigné par son identifiant.
- À la finalisation, les parties sont **assemblées en un seul blob** : par le driver s'il sait le faire
  (`compose`, ADR-0007, ADR-0018 §3), sinon par le serveur, qui écrit en flux les parties enchaînées.
- La finalisation est **synchrone**.

## Opérations (API JSON, sous `/api/v1`)

| Opération | Requête | Réponse |
|---|---|---|
| Démarrer (nouvel objet) | `POST /buckets/{bucket}/uploads` — JSON : nom, type de contenu, métadonnées (facultatifs) | `201` : `uploadId`, `objectId`, `transactionId`, `expiresAt`, `minPartSize`, `status`, `parts` |
| Démarrer (remplacement) | `POST /objects/{id}/uploads` — même corps | `201`, idem |
| Envoyer une partie | `PUT /uploads/{uploadId}/parts/{partNumber}` — corps binaire en flux, `Content-Length` obligatoire | `200` : numéro, taille, ETag (MD5 hexadécimal) |
| Lister les parties | `GET /uploads/{uploadId}` | `200` : l'envoi et ses parties reçues |
| Finaliser | `POST /uploads/{uploadId}/complete` — JSON : liste ordonnée (numéro, ETag) | `201` : l'objet |
| Abandonner | `DELETE /uploads/{uploadId}` | `204` |

Règles (configurables) : parties numérotées de 1 à 10 000, **5 Mio minimum** (`ostore.multipart.min-part-size`) sauf
la dernière de la liste finale ; chaque partie, puis la somme des parties, bornées par `ostore.limits.max-object-size`
(`413 OBJECT_TOO_LARGE`) ; liste finale invalide ou partie trop petite : `400` (`INVALID_PART_LIST`,
`PART_TOO_SMALL`) ; envoi clos : `409 UPLOAD_CLOSED`. Droit d'écriture, comme un dépôt.

ETag final = `md5(concaténation des md5 binaires des parties)-N`, convention reprise de S3, calculé sans relire le
contenu assemblé. Ce n'est **pas** le MD5 du contenu : une copie le garde, et la copie en flux et la migration de
stockage ne vérifient alors que la taille.

## Conception
1. **Démarrer** enregistre tout de suite l'objet `PENDING` (ou, pour un remplacement, la version en attente) et un
   **envoi** rattaché à une transaction (ADR-0016), avec les mêmes en-têtes que les écritures :
   - sans en-tête : transaction interne de `ostore.multipart.default-ttl` (24 h, au plus `ostore.transactions.max-ttl`),
     validée d'office par la finalisation : l'objet est actif dès `complete`, comme un dépôt simple ;
   - `X-OStore-Pending-Ttl` : transaction implicite de cette durée ; l'objet attend le commit du client ;
   - `X-OStore-Transaction-Id` : l'envoi rejoint la transaction du client ; l'objet attend son commit.

   Pas de prolongation automatique. Un remplacement verrouille l'objet visé dès le démarrage (ADR-0016) ; avant la
   finalisation, l'objet en attente n'a pas de contenu : le lire ou le copier est refusé (`409 UPLOAD_IN_PROGRESS`).
2. Chaque **partie** est un blob ordinaire écrit par la SPI (`StorageDriver.write`, intention de purge avant écriture)
   et enregistrée dans `OST_UPLOAD_PART`. Renvoyer un numéro remplace la partie, et l'ancienne part en purge.
3. **Finaliser** vérifie la liste (ordre, ETags, tailles), assemble les parties **hors de tout verrou de base** dans
   un blob neuf, puis, en une unité de travail, renseigne le contenu de l'objet en attente, marque l'envoi terminé et
   planifie la purge des blobs des parties.
4. **Abandonner** (`DELETE`), rollback ou expiration de la transaction : les parties partent dans `OST_BLOB_PURGE`.
   Un `commit` avec un envoi ouvert est refusé (`409 UPLOAD_IN_PROGRESS`). L'abandon d'un envoi démarré sans en-tête
   annule sa transaction interne ; avec `Pending-Ttl` ou `Transaction-Id`, le client connaît la transaction et a pu y
   écrire autre chose : l'abandon retire seulement l'objet (ou le remplacement) en attente, et la transaction reste
   ouverte. Un démarrage qui échoue après avoir créé l'objet en attente est défait : une transaction créée par ce
   démarrage (sans en-tête ou `Pending-Ttl`), que le client ne connaît pas encore, est annulée ; dans une transaction
   rejointe, seul l'objet en attente est retiré.

## Conséquences
- **La SPI des drivers évolue de façon compatible** : méthode par défaut `compose(parts, target)`, qui renvoie `false`
  (ADR-0007, ADR-0018 §3). FileSystem concatène par canal ; S3 assemble côté S3 (`UploadPartCopy`) sans transit.
- Un seul modèle de contenu : aucune lecture par parties, aucune table lue à chaque lecture.
- Coût : sans assemblage natif, la finalisation relit et réécrit les parties en flux (une minute ou plus pour
  10 Gio) ; la finalisation étant synchrone, les délais des clients et des proxys sont à régler (guide « Envoi en
  plusieurs parties »).
- Limite acceptée : dans une transaction du client, le démarrage crée l'objet en attente puis enregistre l'envoi ; un
  arrêt entre les deux peut laisser un objet vide que le client pourrait valider.
- Preuve : TI `Multipart*IT` (parties en désordre et parallèles, remplacement, transactions, abandon) et
  `MultipartPostgresIT` (600 Mio en parties parallèles à mémoire bornée).
