# ADR-0017 — Console d'administration

- Statut : **Accepté** (validé par l'utilisateur le 2026-11-30, tâche T4.1). Historique : choix du 2026-09-30
  (console avant la sécurité, consultation et actions) ; 2026-10-12 : composants façon shadcn, pas de PrimeVue ;
  2026-11-30 : **Svelte** à la place de Vue 3, statistiques de bucket à la demande, filtre `expiresBefore`, pas
  d'aperçu des contenus ; 2026-12-01 : dérogation de licence pour les outils de build, étendue à la MPL-2.0 (T4.5) ; 2026-12-02 : contenu
  du tableau de bord (T4.7), driver des buckets (T4.9).

## Contexte
Les exploitants veulent consulter et administrer les buckets, les objets et les transactions sans écrire
d'appels HTTP. OStore n'expose qu'une API JSON (ADR-0014) et n'est pas authentifié avant le jalon sécurité
(ADR-0008) ; il n'écoute que sur `127.0.0.1` par défaut d'ici là.

## Décision

### 1. Une SPA Svelte, cliente de la seule API publique
- Une SPA **Svelte 5 + TypeScript**, construite avec **SvelteKit** et `adapter-static` en mode SPA (rendu serveur
  désactivé) : le build produit des fichiers statiques, embarqués dans le jar et servis par l'application. Aucun
  Node ni moteur JavaScript à l'exécution.
- Elle n'appelle **que** l'API JSON du contrat (`/api/v1`) : pas d'API interne, tout ce que fait la console, un
  client peut le faire.
- Client TypeScript **généré** depuis la spécification OpenAPI (`openapi-typescript` + `openapi-fetch` : types
  seuls, sans runtime lourd). La spécification reste générée depuis le contrat (ADR-0003) : elle est versionnée
  dans `ostore-console` et un TI échoue si elle ne correspond plus au contrat.
- Composants à la manière de **shadcn** : **shadcn-svelte** copie le code des composants **dans le dépôt**, qui nous
  appartient et que l'on adapte librement. Ils reposent sur les primitives sans style de **Bits UI**
  (accessibilité : clavier, focus, ARIA) et sur **Tailwind CSS** ; icônes **Lucide**. Aucune dépendance à une
  bibliothèque de composants packagée ; pas de store global tant qu'il n'est pas nécessaire.
- **Licences** : toute dépendance du front embarquée dans la console doit être sous licence MIT, ISC, Apache 2.0 ou
  BSD, et sans offre commerciale imposée pour les fonctions utilisées. Dérogation (2026-12-01) : un outil qui ne
  sert qu'au build, sans être embarqué ni servi au navigateur, peut aussi avoir une autre licence permissive
  compatible Apache 2.0 (ex. Python-2.0 d'`argparse`, tiré par `openapi-typescript` ; CC0, 0BSD, BlueOak), ou une
  licence copyleft faible compatible Apache 2.0 (MPL-2.0 de `lightningcss`, compilateur CSS de Tailwind 4) ; jamais
  pour ce qui est embarqué.

### 2. Un module dédié, retirable (ADR-0002)
- Module `ostore-console` : les sources dans `src/main/frontend`, compilées par Maven via
  `frontend-maven-plugin`. Ce plugin installe une version de Node **locale au projet** : le wrapper Maven suffit,
  sans Node installé sur le poste ni en CI.
- Le jar ne contient que les ressources statiques (`classpath:/ostore-console/`) et une auto-configuration
  Spring de quelques lignes : pas de logique métier.
- `ostore-server` dépend du module ; le retirer supprime la console.

### 3. Désactivable en configuration
- `ostore.console.enabled` (défaut **`false`**) : désactivée, `/console/**` répond `404`. Tant que
  l'API n'est pas authentifiée, l'activer n'est acceptable qu'en développement ou sur un réseau de confiance.
- Servie sous `/console` (chemin de base de la SPA), même origine que l'API (pas de CORS). Toute route inconnue
  sous `/console/**` renvoie `index.html` (routes de la SPA).
- Développement : le serveur de développement de Vite relaie `/api` vers l'application locale.

### 4. Périmètre v1

| Écran | Contenu |
|---|---|
| Tableau de bord | Nombre de buckets, transactions ouvertes, transactions proches de l'échéance (fenêtre de 15 min, 1 h ou 24 h) avec les 10 plus proches ; volume par bucket ; actualisation toutes les 30 s |
| Buckets | Liste avec leur driver, création (choix du driver), suppression ; volume et nombre d'objets sur le détail |
| Objets d'un bucket | Liste paginée filtrable par nom, détail (métadonnées, statut), téléchargement, dépôt, remplacement, copie, suppression |
| Transactions | Liste paginée filtrable par statut, par référence et par échéance ; détail avec ses objets ; commit, rollback, prolongation |

- Toute action irréversible (suppression, commit, rollback) passe par une confirmation.
- Tableau de bord, sans comptage dans l'API (§5) : chaque indicateur lit une page de 1 000 au plus et affiche
  « 1 000+ » au-delà ; le volume par bucket appelle le détail de chacun des 50 premiers buckets (quatre appels à la
  fois), au chargement et sur le bouton Actualiser seulement ; l'actualisation automatique ne relit que les
  indicateurs, et seulement quand la page est visible.
- **Pas d'aperçu des contenus** : le contenu d'un objet est toujours servi en pièce jointe, avec une CSP
  `sandbox` (ADR-0015 §3) ; la console propose de le télécharger.

### 5. Compléments du contrat
Ils servent à tous les clients, pas seulement à la console :
- `GET /api/v1/transactions?status=&reference=&expiresBefore=&limit=&continuationToken=` : liste paginée par
  identifiant. `expiresBefore` (ISO-8601) sert les transactions proches de l'échéance, par l'index
  `(STATUS, EXPIRES_AT)` existant. Migration `V1_4_0` : index sur la référence client.
- `GET /api/v1/buckets/{name}` renvoie `objectCount` et `totalSize` des objets actifs, **calculés à la demande**
  (`COUNT` / `SUM`, index `(BUCKET_ID, STATUS)`) et absents de la liste des buckets, pour qu'elle reste peu
  coûteuse. Le coût sur de très gros buckets est à revoir au jalon M7 si besoin.
- Driver des buckets (2026-12-02, T4.9) : `BucketResponse` porte `driver` (instance configurée, ex. `local`) et
  `driverType` (`filesystem`, `s3`…) ; `GET /api/v1/drivers` liste les instances (identifiant, type, celle par
  défaut), **jamais leurs propriétés** (racine, endpoint, identifiants) ; `CreateBucketRequest.driver`, facultatif,
  choisit l'instance d'un nouveau bucket (driver par défaut sinon, `400 UNKNOWN_STORAGE_DRIVER` s'il n'est pas
  configuré). Aucun endpoint ne change ensuite le driver d'un bucket : ses blobs restent sur leur backend.

### 6. Tests (ADR-0011)
- Un TI Java traversant : console servie quand elle est activée, `404` sinon, repli sur `index.html` ;
  spécification OpenAPI à jour.
- Côté front : `svelte-check` (typage contre le client généré) et lint dans le build ; tests unitaires Vitest
  réservés aux règles pures (formatage des tailles, des durées…).
- Tests navigateur (Playwright) : hors v1, à rediscuter si la console grossit.

## Conséquences
- Le build requiert le téléchargement de Node (mis en cache en CI).
- Nouveau point de risque tant qu'il n'y a pas d'authentification : la console est désactivée par défaut, OStore
  n'écoute qu'en local, et la documentation le rappelle. Le jalon sécurité couvrira l'API **et** la console.

## Options écartées
- **Vue 3 + shadcn-vue** (choix initial du 2026-09-30) : remplacé par Svelte, à la demande de l'utilisateur.
- **Rendu côté serveur (SvelteKit en SSR)** : demanderait d'exécuter Node ou un moteur JavaScript à côté de la
  JVM ; la SPA statique suffit.
- **Console dans `ostore-server`** : impossible à retirer séparément, et le build Node s'imposerait au backend.
- **API interne dédiée à la console** : une surface de plus à sécuriser au jalon M5 ; l'API publique suffit.
- **Compteurs de bucket tenus à jour** (`OBJECT_COUNT`, `TOTAL_SIZE`) : lecture instantanée, mais une ligne de
  bucket verrouillée à chaque écriture.
- **Endpoint de statistiques dédié** : une ressource de plus ; le filtre `expiresBefore` suffit au tableau de bord.
- **Aperçu des images** dans la console : écarté en v1, le téléchargement suffit.
- **PrimeVue** : écartée par l'utilisateur à cause de sa politique de licence (thèmes et blocs commerciaux).
- **Composants entièrement faits main** : on garde la maîtrise du code avec shadcn-svelte, sans réécrire
  l'accessibilité des composants interactifs (dialogues, menus, listes déroulantes).
- **Thymeleaf + htmx** : pas de Node, mais la console appellerait le backend en direct au lieu de consommer
  l'API publique.
- **Angular / React** : équivalents ; Svelte est retenu par l'utilisateur.
