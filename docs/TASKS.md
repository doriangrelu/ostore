# Backlog des tâches

Méthode : voir [conventions/workflow.md](conventions/workflow.md).
Statuts : ⬜ À faire · 🟦 En cours · 🟨 À valider (utilisateur) · ✅ Terminée · ⛔ Bloquée
🔒 = validation utilisateur obligatoire avant de passer à « Terminée ».

## M0 — Fondations

| ID | Tâche | Statut | Critères de validation |
|---|---|---|---|
| T0.1 🔒 | Plan, méthode, CLAUDE.md, ADR initiaux | ✅ | Décisions ouvertes tranchées (ADR « Proposé » → « Accepté ») |
| T0.2 | `git init`, `.gitignore`, `.gitattributes`, LICENSE Apache 2.0, NOTICE | ✅ | Fichiers présents, remote `origin` configuré (en-tête de licence des sources → T0.4) |
| T0.3 | POM parent + wrapper Maven, Spring Boot 4.1.1, modules | ✅ | `./mvnw verify` vert sur Java 25 (Temurin 25.0.3, Maven 3.9.16) |
| T0.3b | Restructuration anti sur-découpage : `contract`, `drivers/{spi,filesystem,s3}`, `server` (packages) | ✅ | 7 modules Maven, `./mvnw verify` vert ; ADR-0002 révisé |
| T0.4 | Qualité : Spotless (palantir + en-tête licence), Enforcer (Java 25, Maven 3.9), JaCoCo, ArchUnit | ✅ | Violation volontaire de format → build rouge ; dépendance Spring dans `domain` → build rouge (vérifié) |
| T0.5 | CI GitHub Actions + qualimétrie : build/tests, rapports, couverture PR, SonarCloud (optionnel), CodeQL, dependency review, Dependabot | ✅ | Pipelines CI et CodeQL verts sur `main` ; SonarCloud actif une fois `SONAR_TOKEN` configuré (action mainteneur) |
| T0.6 | Skills projet `.claude/skills/` (voir §Skills) | ✅ | 6 skills créés et référencés dans CLAUDE.md |

## M1 — Tranche « Buckets »

| ID | Tâche | Statut | Critères de validation |
|---|---|---|---|
| T1.1 | Socle technique serveur : Spring Web MVC, Spring Data JDBC, Flyway (PG + Oracle), springdoc, Testcontainers (conteneurs singleton PG + Oracle Free), classe de base des TI | ✅ | L'application démarre sur PG et sur Oracle dans un TI ; CI verte |
| T1.2 🔒 | Migration `OST_BUCKET` PG + Oracle selon les conventions (tables → index → PK/UK → checks → commentaires), placeholders de tablespace Oracle | ✅ | Relue par l'utilisateur ; appliquée sur les 2 SGBD par le TI |
| T1.3 | Domaine + cas d'usage buckets (`BucketName` avec règles de nommage, création, consultation, liste, suppression d'un bucket vide) | ✅ | Test unitaire paramétré des règles de nommage (seul test unitaire justifié) |
| T1.4 🔒 | Contrat `BucketApi` + DTO validés + erreurs `ProblemDetail` ; contrôleur = `implements` ; OpenAPI généré | ✅ | Relu par l'utilisateur ; ArchUnit : contrôleur REST sans annotation de mapping propre |
| T1.5 | ~~API S3 buckets (XML)~~ : livrée puis **retirée** (ADR-0014, API JSON uniquement) | ❌ | — |
| T1.6 | **TI traversant buckets** | ✅ | Scénarios lisibles par SGBD : créer → lire → lister → supprimer → absent ; doublon (409) et nom invalide (400) refusés |

## M2 — Tranche « Objets »

| ID | Tâche | Statut | Critères de validation |
|---|---|---|---|
| T2.1 | SPI `StorageDriver` + kit de conformité (`test-jar`) + stratégies de chemins (`date`/`hashed`/`flat`) | ✅ | Kit exécuté par chaque driver ; chemins sûrs testés |
| T2.2 | Driver FileSystem (écriture atomique, chemin fourni par la stratégie) | ✅ | Kit vert |
| T2.3 | Driver S3 (AWS SDK v2) | ✅ | Kit vert sur Adobe S3Mock (MinIO ne publie plus d'images) |
| T2.4 | Objets de bout en bout, **désignés par identifiant** (nom libre) : migrations `V1_1_0` + `V1_2_0`, domaine, API JSON (création/lecture+Range/métadonnées/remplacement/copie/liste/suppression, `X-OStore-Meta`), purge asynchrone, chemins stockés en base | ✅ | — |
| T2.5 | **TI traversants objets** | ✅ | Aller-retour via le client du contrat ; fichier de 3 Gio avec `-Xmx512m` ; lecture `Range` ; même scénario sur chaque driver |

## M3 — Tranche « Transactions » (ADR-0016)

| ID | Tâche | Statut | Critères de validation |
|---|---|---|---|
| T3.1 🔒 | Design de l'API des transactions (ADR-0016) | ✅ | Validé par l'utilisateur (TTL 15 min / 24 h, remplacement transactionnel inclus) |
| T3.2 | Migration `V1_3_0` : `OST_TRANSACTION`, statut / transaction / remplacement sur `OST_OBJECT` | ✅ | Appliquée sur PostgreSQL et Oracle par les TI |
| T3.3 | Domaine : machine à états, politique de durée de vie, objets en attente et remplacements | ✅ | Test unitaire de la machine à états |
| T3.4 | Cas d'usage : ouverture, commit, rollback, prolongation, expiration ; écritures transactionnelles (création, copie, remplacement) sous verrou | ✅ | — |
| T3.5 | API : `TransactionApi`, en-têtes `X-OStore-Transaction-Id` / `X-OStore-Pending-Ttl`, lecture de la version en attente | ✅ | — |
| T3.6 | **TI traversants transactions** | ✅ | Commit, rollback, expiration implicite, remplacement en attente, prolongation et erreurs ; sur PostgreSQL et Oracle |

## M3b — Durcissement (revue indépendante du 2026-11-27) — ✅ terminé le 2026-11-30

Constats et décisions : [revue du 2026-11-27](revues/2026-11-27-revue-independante.md). À livrer avant la
suite du jalon M4.

| ID | Tâche | Statut | Critères de validation |
|---|---|---|---|
| T3b.1 | `Range` ignoré (plusieurs plages, inversé) : contenu complet servi en un passage, sans relecture par Spring (ADR-0015 §3) | ✅ | Défaut **non reproduit** : Spring exclut `InputStreamResource` de sa gestion des plages (`isResourceType`, Spring MVC 7.0.9). Garde-fou : `ObjectScenarios` (multi-plages et inversé → `200` complet), commentaire dans `ObjectController` |
| T3b.2 | Objets `PENDING` réservés à leur transaction : remplacement, suppression, copie ; copie en transaction = version en attente ; conflits vérifiés avant l'envoi (ADR-0016 révisé) | ✅ | TI sur PG et Oracle : remplacement, suppression et copie d'un `PENDING` sans sa transaction → `409` ; copie dans sa transaction → copie `PENDING`, annulée avec elle ; copie d'une version en attente |
| T3b.3 | Verrou de ligne sur l'objet visé (remplacement, suppression dans une `UnitOfWork`), pris après celui de la transaction ; violation d'unicité → `409 OBJECT_LOCKED` ; bascule du remplacement au commit ramenée dans le domaine (directive 3) | ✅ | `GatedDriver*IT` (PG et Oracle, driver de test `gated`) : remplacement hors transaction pendant une mise en attente non validée → attend puis `409`, et le commit applique la version préparée (rouge sans le verrou) ; mises en attente concurrentes et suppression contre mise en attente sans `500` (rouge avant correctif) |
| T3b.4 | Contenu jamais affiché par le navigateur : `attachment` toujours (nom par défaut = id), `nosniff`, CSP `sandbox` ; id de transaction retiré du message `OBJECT_LOCKED` | ✅ | `ObjectScenarios.should_never_let_the_browser_render_a_stored_content` (objet HTML sans nom) ; `TransactionScenarios` : `OBJECT_LOCKED` cite l'objet, pas la transaction ; rouges avant correctif |
| T3b.5 | Taille maximale `ostore.limits.max-object-size` (10 Gio par défaut) → `413 OBJECT_TOO_LARGE` avant écriture (dépôt, remplacement, copie) ; `Content-Type` de plus de 255 caractères → `400 INVALID_CONTENT_TYPE` (ADR-0018 §1) | ✅ | `ObjectLimitPostgresIT` (limite abaissée à 1 Kio) : dépôt et remplacement au-delà refusés, contenu intact ; copie d'un objet antérieur à la limite refusée sans lire son blob (absent) ; type trop long refusé ; rouges avant correctif. Contrôles placés avant toute écriture de blob |
| T3b.6 | Driver S3 : multipart natif au-delà du seuil, parties copiées dans un fichier temporaire (reprise possible par le SDK), `AbortMultipartUpload` en cas d'échec (même thread interrompu), `abort()` d'un téléchargement fermé avant la fin, pool et délais configurables (ADR-0018 §2 et §4) | ✅ | Kit de conformité vert ; `S3StorageDriverIT` (S3Mock) : 600 Mio envoyés en 120 parties avec un tas de 512 Mio, relus à l'identique ; envoi trop court abandonné, sans upload ouvert ni blob ; `AbortOnEarlyCloseInputStreamTest` (exception à ADR-0011 : effet non observable par le réseau) ; rouges avec les fonctions neutralisées. Reprise d'une partie après un 503 non testée (S3Mock ne sait pas l'injecter) |
| T3b.7 | SPI : copie native optionnelle (méthode par défaut), FileSystem et S3, repli en flux entre instances (ADR-0018 §3) | ✅ | Kit de conformité étendu (copie identique, source intacte, source absente signalée sans cible) vert sur les deux drivers ; `S3StorageDriverIT` : 12 Mio copiés par S3 en trois parties ; TI de copie inchangés et verts (copie native) ; `StreamedCopyScenarios` couvre le repli en flux (driver `gated`) ; rouges avant correctif |
| T3b.8 🔒 | Robustesse des erreurs : métadonnée à valeur vide refusée en `400 INVALID_METADATA` (décision du 2026-11-30), expiration isolée par transaction, jeton de continuation invalide → `400 INVALID_CONTINUATION_TOKEN`, `DomainException` scellée (erreur interne tracée, sans détail dans la réponse), échec de planification de purge conservé en `suppressed` | ✅ | `ObjectScenarios` (PG et S3 en local, Oracle en CI) : métadonnée vide et jeton invalide refusés en 400 (rouge avant correctif) ; scénarios d'expiration verts avec le job remanié. Non testés faute de pouvoir provoquer l'échec : expiration d'une transaction en échec, échec de planification de purge |
| T3b.9 | Purge : délai de grâce `ostore.purge.delay`, intention de purge enregistrée avant l'écriture du blob (`ostore.purge.orphan-delay`, migration `V1_3_1`), lot limité en SQL, suppressions de blobs hors transaction SQL (ADR-0006 révisé) | ✅ | `GraceDelayPostgresIT` : blob remplacé conservé pendant le délai de grâce puis purgé ; `OrphanPurgePostgresIT` : blob d'un dépôt interrompu avant l'enregistrement purgé à l'échéance ; rouges avant correctif. Intention prise en charge non annulable (`CLAIMED_AT`). Migration `V1_3_1` appliquée sur PostgreSQL en local, Oracle en CI |
| T3b.10 | Clôture des transactions sans N+1 sous verrou : annulation et expiration en SQL ensembliste ; commit avec la règle de bascule dans le domaine et des écritures en ordres ensemblistes et lots JDBC (décision du 2026-11-30) ; pool JDBC documenté et configurable | ✅ | TI transactions et écritures concurrentes verts sur PostgreSQL en local, Oracle en CI. `TransactionScenarios` : deux remplacements validés ensemble, avec nom et métadonnées. Nombre d'allers-retours d'écriture indépendant du nombre d'objets, vérifié en relecture (décision du 2026-11-30 : pas d'outil de comptage) ; écart : le commit lit encore deux fois chaque remplacement (métadonnées chargées par Spring Data), noté dans l'ADR-0016 |
| T3b.11 🔒 | CI et défauts réseau : `SONAR_TOKEN` limité à l'étape Sonar, `persist-credentials: false` sur les checkouts ; écoute sur `127.0.0.1` par défaut jusqu'à M5 (décision du 2026-11-30) | ✅ | CI verte ; TI verts sur `127.0.0.1`. Somme SHA-256 du wrapper Maven écartée le 2026-11-30 (téléchargement refusé), en suivi |

Suivis hors de ce jalon : listage par préfixe en O(taille du bucket) et rétention de `OST_TRANSACTION`
(M7, exploitation) ; acteurs des transactions (fait en T5.6) ; refuser les
caractères de mise en forme Unicode (bidi, catégorie Cf) dans les noms d'objets, qui maquillent l'extension
du fichier téléchargé ; somme `distributionSha256Sum` du wrapper Maven (CI).

## M4 — Console d'administration (ADR-0017)

| ID | Tâche | Statut | Critères de validation |
|---|---|---|---|
| T4.1 🔒 | Design de la console et des compléments du contrat (ADR-0017) | ✅ | Validé par l'utilisateur le 2026-11-30 : Svelte à la place de Vue 3, statistiques à la demande, filtre `expiresBefore`, pas d'aperçu |
| T4.2 | Contrat : liste des transactions (filtres statut réel / référence / `expiresBefore`, pagination) ; `objectCount` et `totalSize` sur le détail d'un bucket ; migration `V1_4_0` | ✅ | `TransactionScenarios` : filtres combinés, pagination et jeton invalide ; `ObjectScenarios` : statistiques du détail sans l'objet en attente, absentes de la liste ; verts sur PostgreSQL en local et sur Oracle en CI (146 tests) |
| T4.3 | Module `ostore-console` : build SvelteKit (`adapter-static`, mode SPA) via `frontend-maven-plugin` (Node local), auto-configuration `ostore.console.enabled`, repli SPA | ✅ | `ConsolePostgresIT` : console servie si activée (accueil, route de la SPA même avec des points, fichier du build servi avec un cache durable, fichier absent en `404`, `/console` mène à `/console/`, `index.html` revalidé, en-têtes anti-cadre et `nosniff`) ; `OpenApiIT` : `404` par défaut. Le build installe son propre Node 22 (indépendant de celui du poste). Lockfile npm résolu sur le registre public |
| T4.4 | Spécification OpenAPI versionnée dans la console, client TypeScript généré | ✅ | `OpenApiIT` : échec si `openapi/ostore.json` diverge de la spécification publiée (régénération par `OSTORE_OPENAPI_UPDATE=true`) ; types générés par `openapi-typescript`, client `openapi-fetch` ; `svelte-check` vert dans le build Maven, et rouge sur un appel hors contrat ; CI verte sous Linux (149 tests) |
| T4.5 | Écrans buckets et objets (liste, détail, dépôt en flux, téléchargement, remplacement, copie, suppression) | ✅ | Vérification manuelle ; confirmation avant toute suppression |
| T4.6 | Écrans transactions (liste filtrée, détail et objets, commit, rollback, prolongation) | ✅ | Vérification manuelle |
| T4.7 | Tableau de bord | ✅ | Vérification manuelle |
| T4.8 | CI (cache Node) et documentation (activation, mode développement, avertissement sécurité) | ✅ | CI verte |
| T4.9 | Driver des buckets : `driver` et `driverType` dans `BucketResponse`, `GET /api/v1/drivers`, choix du driver à la création ; affichage dans la liste, le détail et le tableau de bord (volume par driver) | ✅ | TI buckets (drivers listés, driver par défaut ou choisi, driver inconnu) ; vérification manuelle |
| T4.10 | Drivers décrits (ADR-0019 §1) : `description`, propriétés non secrètes et réglages de bucket dans la SPI ; `GET /api/v1/drivers` enrichi, `GET /api/v1/drivers/{id}`, `GET /api/v1/layouts` ; page Drivers de la console | ✅ | TI drivers (aucun secret exposé) ; vérification manuelle |
| T4.11 | Réglages de stockage du bucket (ADR-0019 §2) : stratégie et emplacement relatif, à la création et modifiables (`NEW_BLOBS_ONLY`), révision de stockage ; onglet Stockage de la console | ✅ | TI : chemin des nouveaux blobs, emplacement hors racine refusé, existant inchangé |
| T4.12 | Migration `FULL` des blobs (ADR-0019 §3) : révision de stockage de chaque objet (`OST_OBJECT.STORAGE_REVISION`), file, tâche de fond sûre en cluster, suivi de progression | ✅ | TI : déplacement, remplacement concurrent, objet en attente, reprise après échec, S3 |
| T4.13 | Migration `ON_ACCESS` (ADR-0019 §3) : mise en file à la lecture ; progression dans la console | ✅ | TI : lecture inchangée, objet déplacé après lecture, jamais lu = en place |
| T4.14 | Emplacement du blob d'un objet (ADR-0019 §1) : `GET /api/v1/objects/{id}/storage` (driver, chemin enregistré, adresse résolue par le driver, révisions) ; carte Stockage du détail d'un objet | ✅ | TI : chemin et adresse sous la racine, révision ancienne après changement ; drivers : adresse filesystem et `s3://` |

## M5 — Sécurité (ADR-0008)

| ID | Tâche | Statut | Critères de validation |
|---|---|---|---|
| T5.1 🔒 | Design de l'authentification de l'API et de la console (ADR-0008) | ✅ | Validé par l'utilisateur le 2026-12-03 : JWT ou opaque, console en code d'autorisation côté serveur, droits globaux, Keycloak en Testcontainers |
| T5.2 | Resource Server JWT ou opaque (`ostore.security.token-type`), sécurité active par défaut et désactivable, écoute selon l'activation, `401`/`403` en `ProblemDetail` | ✅ | TI Keycloak : sans jeton `401`, autre émetteur `401`, JWT et opaque acceptés ; sécurité coupée = comportement actuel ; démarrage refusé si mal configurée |
| T5.3 | Droits globaux tirés d'un claim configurable, contrôle par route, `GET /api/v1/me` ; contrat et OpenAPI | ✅ | ✔ `SecurityJwtPostgresIT`, `SecurityOpaquePostgresIT` (chaque droit sur ses routes, `403` sinon), `SecurityRolesClaimPostgresIT` (`realm_access.roles`), `SecurityPropertiesTest` ; CI verte |
| T5.4 | Console : connexion OIDC côté serveur, session + CSRF sur `/api`, déconnexion, actions masquées selon les droits | ✅ | ✔ `ConsoleLoginPostgresIT` (connexion, droits du jeton d'accès, CSRF, 401 sans boucle, déconnexion, jeton sans session), `login.test.ts`, `rights.test.ts` ; vérification manuelle (Keycloak local, lecteur et administrateur) ; CI verte |
| T5.5 | Documentation (guide, configuration Keycloak d'exemple, Docker, SECURITY.md), CSP complète de la console, démonstration | ✅ | ✔ `ConsolePostgresIT` (CSP de la page) ; aucune violation CSP sur les écrans, sécurité active ; Docker Compose lancé sur volumes vides : jetons `curl` acceptés (bucket `201` par `demo-admin`, dépôt `201` et drivers `403` pour `demo-app`), console en `reader` (lecture seule) et `admin`, déconnexion ; CI verte |
| T5.6 | Transactions partagées, acteurs tracés (ADR-0008 §5) : qui ouvre, clôt et prolonge en dernier (sujet du jeton et nom lisible), dans l'API et la console ; aucune opération réservée (décision du 2026-12-04) | ✅ | ✔ `TransactionTest`, `ActorTest`, `SecurityJwtPostgresIT` et `SecurityOpaquePostgresIT` (`should_record_who_acts_on_a_transaction`, transaction implicite comprise), `SecurityDisabledPostgresIT` (rien tracé), `ConsoleLoginPostgresIT` (nom de l'administrateur) ; console vérifiée ; CI verte |

## M6 — Multipart (ADR-0010)

| ID | Tâche | Statut | Critères de validation |
|---|---|---|---|
| T6.1 | SPI : `compose(parts, target)` facultatif (ADR-0007, ADR-0018 §3), implémenté par FileSystem (concaténation par canal) et S3 (`UploadPartCopy`) | ✅ | Commit `570c85d` : kit de conformité étendu à `compose` ; test du driver S3 sur S3Mock |
| T6.2 | Envoi d'un nouvel objet en parties : démarrer, envoyer (flux, parallèle, renvoi), lister, finaliser (assemblage), abandonner ; migrations `V1_8_0` (`OST_UPLOAD`, `OST_UPLOAD_PART`) ; `ostore.multipart.*` | ✅ | Commits `d73bb0d` et `a071b5f` : `MultipartScenarios` (`MultipartPostgresIT`, `MultipartOracleIT`, `MultipartS3IT`) ; `MultipartDisabledPostgresIT` (501) ; `MultipartLimitPostgresIT` (413) ; copie et migration d'un objet assemblé (`StreamedCopyScenarios`) |
| T6.3 | Remplacement en parties, modes transactionnels (sans en-tête, `Pending-Ttl`, transaction rejointe), verrou à l'enregistrement, `commit` refusé avec un envoi ouvert, abandon à la clôture de la transaction | ✅ | Commit `ce928fa` : `MultipartScenarios` (`should_replace_an_object_in_parts`, `should_lock_the_target_at_start`, `should_refuse_commit_and_content_while_uploading`, `should_abort_open_uploads_when_the_transaction_ends`) sur PostgreSQL, Oracle et S3 |
| T6.4 | Preuve de charge légère et documentation : guide « Envoi en plusieurs parties », configuration, ADR-0010 révisé, PLAN | ✅ | `MultipartPostgresIT.should_upload_hundreds_of_megabytes_in_parallel_parts_with_bounded_memory` : 600 Mio en 38 parties de 16 Mio, 8 fils, `-Xmx512m` (`maxMemory` < 600 Mio vérifié), SHA-256 identique et `Range` d'1 Mio à cheval sur deux parties ; commit `docs(multipart): document uploads in parts` |
| T6.5 | Console : envoi en parties au-delà d'un seuil (parallèle, progression, reprise) | ✅ | `multipart.test.ts` (15 tests : découpage 16/16/8 Mio, 4 parties au plus en vol, nouvelles tentatives, erreur reprenable, reprise des parties manquantes, repli sur le flux simple, annulation) ; `npm run check` et `npm run test` verts ; vérification dans le navigateur par le contrôleur |

## M7 — Exploitation (ADR-0005, ADR-0020)

| ID | Tâche | Statut | Critères de validation |
|---|---|---|---|
| T7.1 | Sondes de santé : liveness et readiness (base de données) publiques, `HEALTHCHECK` de l'image et de la composition (ADR-0020) | ✅ | Commit `fc9d43f` : `HealthPostgresIT` (probes `200`, sans détail ni composant, autres chemins `/actuator/**` en `404`, jamais de redirection) ; vérification manuelle : conteneur `healthy` |
| T7.2 | Démarrage sur un schéma appliqué à part : `ostore.database.migrate=false` valide le schéma sans le modifier et refuse s'il est en retard ou divergent | ✅ | Commits `91fb4f1` et `f741aa6` : `SchemaValidationPostgresIT` (base à jour, en retard, vide, divergente refusées avec versions et scripts, schéma plus récent toléré, configuration de Flyway identique à celle des TI) |
| T7.3 | Oracle à deux comptes : tablespaces des tables et index, droits et synonymes (privés ou publics) par scripts répétables, ou schéma courant | ✅ | Commits `8bab044` et `e2281b0` : `DeploymentOracleIT` (tablespaces, synonymes privés, synonymes publics, `CURRENT_SCHEMA`, répétables non appliqués refusés ; chaque cas migré par le propriétaire puis utilisé par le compte applicatif en `migrate=false`) ; `DatabasePropertiesTest` |
| T7.4 | Commande `render-sql` : migrations rendues en SQL exécutable à part, lignes d'historique de Flyway comprises (`--from`, `--to`, Oracle à deux comptes) | ✅ | Commits `7245fa2` et `9ae9733` : `RenderedSqlPostgresIT`, `RenderedSqlOracleIT` (SQL appliqué, historique et schéma identiques à ceux de Flyway, démarrage en `migrate=false`, aucune migration rejouée) ; `RenderSqlCommandTest` (sommes de contrôle comparées au résolveur de Flyway) |
| T7.5 | Documentation du jalon : guide de déploiement (un seul chemin : rendre, appliquer, démarrer en `migrate=false`, sondes), PLAN, TASKS, CLAUDE.md, précisions de conception | ✅ | Commit `docs(ops): document the M7 operations milestone` |

## M8 — Release (v0.1.0, sans publication Maven)

| ID | Tâche | Statut | Critères de validation |
|---|---|---|---|
| T8.1 | Correctif préalable : le SQL Oracle rendu se termine par `EXIT` | ✅ | Commit `1c358df` : `RenderedSqlOracleIT` |
| T8.2 | `docker.yml` réutilisable (version, jar de la release, `push`), `edge` sur `main` inchangé | ✅ | Commits `d2c317e` et `65a0ea8` : actionlint sans erreur, `edge` publiée sur les push de `main` |
| T8.3 | Workflow `release.yml` (tag, essai, vérification, fichiers, notes, image, release GitHub), `cliff.toml`, `CHANGELOG.md` et introduction de v0.1.0 | ✅ | Commits `8ea93f7` et `782d29a` : actionlint sans erreur, contrôle tag et pom, cinq fichiers produits et somme vérifiée sur un jar 0.1.0, notes sans `chore`/`test`/`style` |
| T8.4 | Documentation de la release : guide [publier une release](guide/releases.md), CONTRIBUTING, README, conventions CI, CLAUDE.md, PLAN, TASKS | ✅ | Commit `docs(release): document how to release OStore` ; `spotless:check` vert, liens relatifs résolus |
| T8.5 🔒 | Publier v0.1.0 : essai du workflow, tag `v0.1.0` sur accord de l'utilisateur, release et image vérifiées, `pom.xml` en `0.2.0-SNAPSHOT` | ⬜ | Essai vert (fichiers et notes relus) ; release GitHub `v0.1.0` avec ses cinq fichiers et notes ; `docker pull ghcr.io/doriangrelu/ostore:0.1.0` ; `main` en `0.2.0-SNAPSHOT` |

## Skills projet à créer (T0.6)

| Skill | Usage |
|---|---|
| `task-workflow` | Démarrer / clôturer une tâche en trunk-based : TASKS.md, vérifications, commit conventionnel, push |
| `new-adr` | Créer un ADR MADR numéroté, le référencer dans l'index |
| `db-migration` | Ajouter une migration en parallèle PG + Oracle selon les conventions (ordre, placeholders, index) |
| `new-storage-driver` | Squelette d'un sous-module `ostore-drivers/ostore-driver-<id>` + branchement du kit de conformité |
| `add-directive` | Reporter une directive utilisateur dans CLAUDE.md + doc concernée |
| `integration-test` | Écrire un TI traversant lisible selon ADR-0011 |
