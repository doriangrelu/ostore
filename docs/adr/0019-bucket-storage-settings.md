# ADR-0019 — Réglages de stockage par bucket, drivers décrits et migration des blobs

- Statut : **Accepté** (validé par l'utilisateur le 2026-12-02 : instance bornée + réglages du bucket,
  identifiants S3 en configuration seulement, réalisation sans attendre M5, choix du mode de migration laissé à
  l'utilisateur, propriétés non secrètes montrées, préfixe seul pour S3, migration à l'accès par file). Complète ADR-0007 (instances nommées) et ADR-0015 §7 (stratégies de chemins).

## Contexte
Aujourd'hui, un bucket référence une **instance de driver** déclarée en configuration
(`ostore.storage.drivers.<id>` : type, stratégie de chemins, propriétés) et ne règle rien lui-même ; la console
montre l'instance et son type (T4.9). L'utilisateur veut :
- une page **Drivers** qui décrit chaque instance (ce que fait le driver, sa stratégie, ses réglages) ;
- **configurer le stockage sur le bucket** : où vont ses objets (sous-dossier, préfixe) et selon quelle stratégie
  de chemins (`date`, `hashed`, `flat`), modifiable ensuite ;
- choisir, à chaque changement, ce que deviennent les blobs déjà écrits.

Contraintes :
- L'API n'est pas authentifiée avant M5 (ADR-0008) : un client ne doit pouvoir ni écrire hors des emplacements
  prévus par l'exploitant, ni lire ou fournir un secret.
- Chaque blob a son chemin enregistré en base (ADR-0015 §7) : changer un réglage n'invalide aucun blob existant.
- Les écritures restent en flux, sans fichier entier en mémoire ; la purge passe par `OST_BLOB_PURGE` (délai de
  grâce, ADR-0015 §5).

## Options pour l'emplacement des réglages (tranché par l'utilisateur)
| Option | + | − |
|---|---|---|
| **Instance bornée + réglages du bucket** (retenue) | L'exploitant fixe les limites (racine, endpoint, identifiants) ; le bucket règle le reste ; rien de dangereux ne passe par l'API | Un nouveau backend (autre racine, autre compte S3) demande toujours une instance en configuration |
| Tout sur le bucket | Souplesse maximale | Chemin absolu et secrets via une API non authentifiée : écriture n'importe où sur le serveur |
| Instances gérées par l'API | Plus de configuration statique | Mêmes risques ; secrets en base |

## Décision

### 1. Drivers décrits
- La SPI (`StorageDriverFactory`) gagne, avec des implémentations par défaut :
  - `description()` : ce que fait le driver, en une ou deux phrases (anglais, comme l'API) ;
  - `publicProperties(Map<String,String>)` : les propriétés **montrables** de l'instance (filesystem : racine ;
    S3 : endpoint, région, bucket S3, préfixe, style de chemin) — **jamais** `access-key`, `secret-key` ni toute
    propriété non listée ;
  - `bucketSettings()` : les réglages qu'un bucket peut fixer sur ce type (§2), avec leur description.
- `GET /api/v1/drivers` (T4.9) renvoie en plus, pour chaque instance : `description`, `defaultLayout`,
  `publicProperties`, `bucketSettings` ; `GET /api/v1/drivers/{id}` le détail d'une instance avec le nombre de
  buckets qui l'utilisent. Les stratégies disponibles sont listées par `GET /api/v1/layouts`
  (nom, description).
- Console : page **Drivers** (liste et détail : description, type, stratégie par défaut, propriétés montrables,
  buckets qui l'utilisent).
- Complément (T4.14, validé par l'utilisateur le 2026-12-03) : pour le diagnostic, la SPI gagne
  `address(BlobPath)` (par défaut vide) : l'adresse d'un blob sur le support, sans secret (filesystem : chemin
  absolu sous la racine ; S3 : `s3://<bucket>/<clé>`, sans endpoint ni identifiants).
  `GET /api/v1/objects/{id}/storage`, endpoint dédié et appelé par le seul détail d'un objet, renvoie le driver, le
  chemin enregistré, cette adresse, la révision du blob et celle du bucket ; les listes et les réponses de dépôt
  n'exposent aucun chemin. Même réserve que la page Drivers avant M5 ; sécurité active, ces informations sont
  réservées au droit d'administration (ADR-0008 §3).

### 2. Réglages de stockage d'un bucket
- Un bucket porte des **réglages de stockage** (`storage`) :
  - `layout` : stratégie de chemins des **nouveaux** blobs ; celle de l'instance par défaut ;
  - `location` : emplacement **relatif** dans l'instance — sous-dossier sous la racine (filesystem), préfixe sous
    le préfixe de l'instance (S3). Vide par défaut.
- Règles de `location` (refus `400 INVALID_STORAGE_SETTINGS`) : relatif, segments `[a-z0-9._-]` séparés par `/`,
  ni `.` ni `..`, 255 caractères au plus ; le driver vérifie en plus que le chemin résolu reste **sous sa racine**
  (filesystem : chemin normalisé). Aucun chemin absolu, aucun secret.
- Le chemin d'un nouveau blob devient `location/<chemin de la stratégie>` ; il est enregistré tel quel en base,
  comme aujourd'hui. Un réglage inconnu du type de driver est refusé.
- Réglages fixés à la création (`CreateBucketRequest.storage`, facultatif) et modifiables ensuite (§3).
- Chaque changement incrémente une **révision de stockage** du bucket (`STORAGE_REVISION`) ; chaque objet retient
  la révision sous laquelle son blob a été écrit.
- Le driver d'un bucket ne change pas (un changement de backend est une copie, hors de cet ADR).

### 3. Changer les réglages : trois modes au choix
`PUT /api/v1/buckets/{name}/storage` avec les nouveaux réglages et un `migration` :

| Mode | Effet |
|---|---|
| `NEW_BLOBS_ONLY` (défaut) | Seuls les blobs écrits ensuite suivent les nouveaux réglages ; l'existant reste en place. Immédiat. |
| `FULL` | Une **migration en tâche de fond** déplace tous les blobs actifs d'une révision antérieure vers les nouveaux réglages. |
| `ON_ACCESS` | Un blob d'une révision antérieure est **mis en file de migration** quand son objet est lu ; la même tâche de fond le déplace. Les objets jamais lus restent en place. |

- Déplacer un blob = écrire le nouveau (copie native du driver si possible, ADR-0018, sinon flux), mettre à jour
  le chemin de l'objet **sous condition** (version optimiste : un remplacement concurrent l'emporte et le nouveau
  blob est purgé), puis planifier l'ancien blob pour purge, avec le délai de grâce : une lecture en cours sur
  l'ancien chemin se termine.
- Les objets **en attente** (transaction ouverte, ADR-0016) ne sont pas déplacés ; ils le seront après validation
  s'ils sont encore d'une révision antérieure.
- La lecture n'écrit jamais : en `ON_ACCESS`, elle ne fait qu'insérer une ligne dans la file (idempotente). Le
  contenu servi est toujours celui du chemin enregistré.
- Suivi : `GET /api/v1/buckets/{name}/storage` renvoie les réglages, la révision et l'état de la migration
  (`mode`, `pending`, `moved`, `failed`, début, fin). Une seule migration active par bucket ; un nouveau
  changement remplace la cible de la précédente (les blobs déjà déplacés le seront à nouveau si nécessaire).
- Tâche de fond sûre en cluster (lots réclamés par `UPDATE` conditionnel ou `FOR UPDATE SKIP LOCKED`, comme la
  purge), avec reprise après erreur et nombre d'essais borné ; un échec définitif est compté et visible.
- Réalisation (T4.12) :
  - chaque ligne de la file est réservée par un **bail** (`ostore.migration.lease`, 15 min par défaut, plus long que
    la copie du plus gros blob) dont l'échéance identifie la réservation : l'issue d'une tentative ne retire ni ne
    modifie une ligne remise en file entre-temps par un nouveau changement ;
  - un déplacement n'est enregistré que vers une révision plus récente que celle de l'objet, et n'est compté que
    pour la migration en cours ;
  - avant de se terminer, une migration remet en file les objets encore écrits sous une révision antérieure : un
    dépôt commencé avant le changement et enregistré après lui ne lui échappe pas ;
  - un remplacement concurrent d'un déplacement répond `409 CONCURRENT_UPDATE` (rejouable) ; une suppression est
    refaite d'elle-même ; une copie en flux dont l'ETag diffère de celui de la source est abandonnée.
- Réalisation (T4.13) :
  - la lecture d'un contenu met l'objet en file par un seul `INSERT … SELECT`, dans sa propre transaction, avant
    d'ouvrir le flux ; sans effet si le bucket ne migre pas à l'accès ou si l'objet est déjà en file ; un échec est
    tracé et n'interrompt jamais la lecture ;
  - une migration `ON_ACCESS` ne se termine pas ; la console montre les blobs déplacés et en file, sans barre de
    progression ; redemander `ON_ACCESS` (ou `FULL`) sans changer les réglages relance la migration et reprend les
    blobs en échec.
- Console : onglet **Stockage** du détail d'un bucket (réglages, révision, migration en cours avec progression),
  choix du mode à chaque modification, avec confirmation.

### 4. Données (migrations Flyway PostgreSQL et Oracle)
- `OST_BUCKET` : `STORAGE_LAYOUT`, `STORAGE_LOCATION`, `STORAGE_REVISION` (défaut 0).
- `OST_OBJECT` : `STORAGE_REVISION` (défaut 0), index `(BUCKET_ID, STORAGE_REVISION)` pour la migration.
- `OST_BLOB_MIGRATION` : file des objets à déplacer (objet, révision cible, essais, date de réclamation), et un
  état par bucket (mode, compteurs, dates).

## Conséquences
- Contrat : `BucketResponse.storage`, `CreateBucketRequest.storage`, nouveaux endpoints `storage`, `drivers/{id}`,
  `layouts` ; code `INVALID_STORAGE_SETTINGS`. Ajouts sans rupture, sauf le constructeur de `BucketResponse`
  (`feat(contract)!`).
- SPI : méthodes par défaut, un driver tiers existant reste compatible ; les drivers fournis les implémentent.
- Risque principal : la migration (`FULL`, `ON_ACCESS`) double temporairement l'espace occupé par les blobs
  déplacés, jusqu'à la purge ; à documenter. Elle se teste par TI (déplacement, remplacement concurrent, objet en
  attente, reprise après échec), y compris sur S3 (S3Mock).
- Avant M5, la page Drivers montre des chemins et endpoints du serveur à quiconque atteint la console : acceptable
  tant que la console reste locale (ADR-0017 §3) ; à réévaluer avec l'authentification.
- Découpage en tâches T4.10 à T4.13 (backlog).
