# Guide d'OStore

Documentation pour **utiliser et exploiter** OStore. Pour comprendre ou faire évoluer le code, voir le
[plan directeur](../PLAN.md), les [décisions d'architecture](../adr/README.md) et les
[conventions](../conventions/workflow.md).

| Je veux… | Lire |
|---|---|
| Lancer OStore et déposer mon premier fichier | [Démarrage rapide](demarrage.md) |
| Comprendre les transactions (dépôt en attente, validation, expiration) | [Transactions](transactions.md) |
| Appeler l'API : buckets, objets, erreurs | [Utiliser l'API](api.md) |
| Envoyer un très gros fichier en parties parallèles et reprises | [Envoi en plusieurs parties](multipart.md) |
| Régler OStore : base, drivers, limites, purge | [Configuration](configuration.md) |
| Déployer : image Docker, Compose, base de données, sécurité | [Déploiement](deploiement.md) |
| Administrer par une interface web | [Console d'administration](../console.md) |
| Publier une release (mainteneur) | [Publier une release](releases.md) |

## En deux phrases

OStore stocke des fichiers (« objets ») rangés dans des **buckets**, derrière **une seule API JSON** décrite par
OpenAPI. Un fichier peut être déposé **en attente** dans une **transaction** : il n'est conservé que si un autre
service valide la transaction avant son expiration, sinon il est supprimé, contenu compris.

## Vocabulaire

| Terme | Sens |
|---|---|
| Bucket | Conteneur d'objets, nommé (3 à 63 caractères : minuscules, chiffres, points, tirets), lié à un driver |
| Objet | Un fichier et ses métadonnées, désigné **par son identifiant** (UUID), jamais par un chemin |
| Driver | Support physique des contenus : `filesystem` (disque) ou `s3` (stockage compatible S3) |
| Transaction | Regroupe des dépôts en attente (`OPEN`) jusqu'à `COMMITTED`, `ROLLED_BACK` ou `EXPIRED` |
| Objet en attente (`PENDING`) | Déposé dans une transaction ouverte : invisible des listes, lisible seulement par son identifiant |

## Référence de l'API

La spécification OpenAPI est générée depuis le contrat Java ; une instance en cours d'exécution la sert :

- `http://127.0.0.1:8080/v3/api-docs` (JSON) ;
- une copie versionnée est dans `ostore-console/src/main/frontend/openapi/ostore.json`.
