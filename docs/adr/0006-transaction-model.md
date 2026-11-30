# ADR-0006 — Modèle de transaction, versions physiques et purge

- Statut : **Accepté** (validé par l'utilisateur, 2026-09-25). Révisé le 2026-11-30 (revue indépendante,
  tâche T3b.9) : délai de grâce, intention de purge avant écriture, réservation des lignes de purge.

## Décision
1. **Version physique par écriture** : chaque `PUT` crée une ligne `OST_OBJECT` et un blob sous une
   clé interne UUID v7. La clé utilisateur n'est jamais utilisée comme chemin physique
   (pas de collision, pas d'injection de chemin, remplacement atomique).
2. **Commit** : en une transaction SQL, les objets `PENDING` passent `ACTIVE`, les anciens `ACTIVE`
   de même clé passent `SUPERSEDED` et sont enfilés dans `OST_BLOB_PURGE`.
3. **Rollback / expiration** : objets `PENDING` supprimés + blobs enfilés dans `OST_BLOB_PURGE`.
4. **Jobs** (virtual threads, planification configurable) :
   - `TransactionExpirationJob` : `OPEN` avec `EXPIRES_AT < now` → `EXPIRED` ;
   - `BlobPurgeJob` : suppression physique idempotente, retry avec backoff exponentiel.
   Les deux sont sûrs en cluster, sans coordination entre instances : l'expiration verrouille chaque
   transaction en `FOR UPDATE SKIP LOCKED` ; la purge lit un lot borné sans verrou (`FETCH FIRST`), puis réserve
   chaque ligne par une mise à jour conditionnelle (bail de 5 minutes) et supprime le blob **hors de toute
   transaction SQL** (révision du 2026-11-30).
5. **Idempotence** : `commit` d'une transaction déjà `COMMITTED` → succès (200) ; `commit` d'une
   transaction `EXPIRED`/`ROLLED_BACK` → `409 Conflict`.
6. **TTL** : défaut et maximum configurables (`ostore.transactions.default-ttl`, `max-ttl`) ;
   **prolongation** possible tant que `OPEN` : `POST /api/v1/transactions/{id}/extend` avec un
   nouveau TTL ; la nouvelle échéance est bornée par `max-ttl` calculé depuis la création
   (`409` sinon), et une transaction déjà expirée ne peut pas être prolongée (`409`).

## Révision du 2026-11-30 : purge plus sûre (T3b.9)
- **Délai de grâce** (`ostore.purge.delay`, 1 minute par défaut) : un blob remplacé ou supprimé n'est purgé
  qu'après ce délai, pour qu'une lecture commencée avant puisse finir.
- **Intention de purge avant écriture** : avant d'écrire un blob neuf, une ligne `OST_BLOB_PURGE` est validée à
  l'échéance `ostore.purge.orphan-delay` (24 h par défaut, plus long que tout dépôt). L'enregistrement de l'objet
  la supprime dans la même transaction SQL ; un échec l'avance à maintenant. Si le serveur s'arrête entre
  l'écriture et l'enregistrement, l'orphelin est purgé à l'échéance. Elle est retrouvée par l'emplacement du blob
  (`IX_OST_BLOB_PURGE_BLOB`, migration `V1_3_1`).
- **Une intention prise en charge ne s'annule plus** : le job date sa première prise en charge (`CLAIMED_AT`). Si
  un dépôt dure plus que `orphan-delay`, l'annulation échoue et l'objet n'est pas enregistré : le client reçoit une
  erreur et recommence, il n'obtient jamais un objet dont le blob serait supprimé.
- **Restes d'écriture hors de portée** : l'intention vise le chemin final du blob. Un arrêt brutal pendant
  l'écriture peut laisser un fichier temporaire `*.tmp-<uuid>` (driver FileSystem) ou un envoi en plusieurs parties
  inachevé (driver S3, nettoyé par la règle de cycle de vie `AbortIncompleteMultipartUpload`, ADR-0018) ; le
  nettoyage des fichiers temporaires anciens reste à faire (jalon M7, exploitation).
