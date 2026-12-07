# CLAUDE.md — OStore

Stockage d'objets avec **une API JSON unique** (sémantiques inspirées de S3, sans compatibilité protocolaire, ADR-0014),
open source (**Apache 2.0**), enrichi d'une mécanique de
**transactions / réservations** : un fichier peut être déposé en état *temporaire* et n'est
conservé que si un tiers (autre micro-service) valide la transaction avant son expiration.

> Ce fichier est la source de vérité des directives. Toute nouvelle directive utilisateur
> doit y être reportée (section « Directives ») **et** dans la doc associée (ADR / conventions).

## Documents de référence

| Document | Rôle |
|---|---|
| [docs/guide/](docs/guide/README.md) | Guide utilisateur et exploitation : démarrage, API, transactions, configuration, déploiement (à tenir à jour avec le code) |
| [CONTRIBUTING.md](CONTRIBUTING.md) · [SECURITY.md](SECURITY.md) | Contribution, signalement de vulnérabilité |
| [docs/PLAN.md](docs/PLAN.md) | Vision, périmètre, architecture cible, roadmap |
| [docs/TASKS.md](docs/TASKS.md) | Backlog : tâches, statut, critères de validation |
| [docs/adr/](docs/adr/) | Décisions d'architecture (format MADR) |
| [docs/conventions/code.md](docs/conventions/code.md) | Conventions Java / clean architecture |
| [docs/conventions/database.md](docs/conventions/database.md) | Conventions SQL, migrations Postgres / Oracle |
| [docs/conventions/workflow.md](docs/conventions/workflow.md) | Méthode de travail (tâches, validation, commits) |
| [docs/conventions/ci.md](docs/conventions/ci.md) | CI GitHub Actions, qualimétrie, activation SonarCloud |

## Directives (à respecter strictement)

1. **Langues** : code, identifiants, messages de log, commits → **anglais**.
   Javadoc, commentaires, documentation (`docs/`, README) → **français**.
2. **Stack** : Java 25, Spring Boot 4.x, virtual threads activés.
   **Build : Maven** multi-module via le wrapper `./mvnw` (jamais Gradle, jamais le Maven installé localement).
3. **Clean architecture** : le domaine ne dépend d'aucun framework. Les dépendances pointent vers le domaine.
4. **Multi-module sans sur-découpage** (ADR-0002) : un module n'existe que s'il est publié ou
   remplaçable séparément → `ostore-contract`, `ostore-drivers/` (SPI + un sous-module par driver),
   `ostore-console` (console retirable), `ostore-server` (tout le backend, couches = **packages**, protégées par ArchUnit).
   Ne jamais créer de module pour une couche interne. Le module `ostore-contract` (interfaces de ressources + DTO annotés et validés)
   publiable seul (ADR-0003) :
   - annotations **Spring MVC** sur les interfaces → utilisables par Spring Cloud OpenFeign,
     OpenFeign (`feign-spring`) et tout générateur ;
   - côté serveur, un contrôleur = `@RestController` + `implements XxxApi`, **rien d'autre** ;
   - la spec **OpenAPI est générée depuis le contrat**, jamais écrite à la main ;
   - le choix et les limites de la technologie cliente (Feign ou autre) relèvent **du client**, pas d'OStore.
5. **Périmètre v1** : Buckets, Objets (fichiers), Transactions. Rien d'autre sans accord explicite.
6. **Drivers de stockage extensibles** : S3 réel, FileSystem ; ajout d'un driver = nouveau module implémentant la SPI.
7. **Base relationnelle** pour les métadonnées : scripts **PostgreSQL** et **Oracle** maintenus en parallèle.
   - Oracle : tablespaces paramétrables (tables **et** index), synonymes optionnels.
   - Instructions séparées au maximum : tables → index → contraintes PK/UK → FK → synonymes/grants.
   - Indexer systématiquement (FK, colonnes de filtre, de tri, de purge).
8. **Persistance** : Spring Data JDBC (ADR-0004), entités de persistance séparées du domaine.
9. **Objets désignés par leur identifiant** (ADR-0015) : `/api/v1/objects/{id}` (UUID v7), jamais par un chemin ;
   le nom est libre, optionnel et non unique. Objets en attente absents des listes, lisibles par leur id (ADR-0009),
   remplacés, supprimés ou copiés **seulement dans leur transaction** (ADR-0016, révision du 2026-11-27).
10. **API JSON uniquement** (ADR-0014) : pas de XML, pas de protocole S3 ni de SigV4 ; tout passe par le contrat.
    **Authentification** (ADR-0008) : OAuth2 Resource Server, JWT ou opaque au choix, droits lecture / écriture /
    administration tirés d'un claim configurable ; console en code d'autorisation côté serveur (session + CSRF) ;
    active par défaut, désactivable ; TI sur Keycloak en Testcontainers.
    **Multipart** : en v1, **non systématique** : uniquement si le client l'initie, désactivable ;
    un `PutObject` simple reste mono-blob (ADR-0010).
11. **Code** : lisible, simple, factorisé, moderne (records, sealed, pattern matching, streams, lambdas, `Optional`).
12. **Méthode** : travailler par tâches (`docs/TASKS.md`), chacune avec critères de validation ;
    une tâche n'est « Terminée » qu'une fois ses critères vérifiés (build + tests) et, pour les tâches
    marquées 🔒, validée par l'utilisateur.
13. **Documenter** tout choix structurant dans un ADR, toute bonne pratique dans `docs/conventions/`.
14. **Commits** : [Conventional Commits 1.0.0](https://www.conventionalcommits.org/en/v1.0.0/), en anglais
    (`<type>(<scope>)!: <description>`), détail dans [workflow.md](docs/conventions/workflow.md).
15. **Trunk-based development** (ADR-0012) : `main` toujours verte, petits incréments intégrés
    au moins chaque jour, fonctionnalités incomplètes derrière un feature flag, jamais de branche longue.
16. **Tests** (ADR-0011) : privilégier **peu de tests d'intégration traversants**, simples et lisibles
    (application réelle + Testcontainers + client construit sur le contrat). Tests unitaires **uniquement** pour
    une règle pure et combinatoire. Pas de mock de nos propres classes, pas d'objectif de nombre de tests.
17. **Packages typés** : un package = un seul type de classe (model, exception, service, controller,
    handler, mapper, entity, repository, adapter, converter, config, properties, dto…), jamais de mélange ;
    **pas de `record` pour les services** (isolation des ports). Détail : `docs/conventions/code.md`,
    vérifié par `PackageConventionTest`.
18. **Dates en UTC** : `Instant` dans le code, précision à la microseconde (commune aux SGBD), stockées en
    `TIMESTAMP WITH TIME ZONE` à `+00:00` quel que soit le fuseau de la JVM (convertisseur `JdbcValue`,
    vérifié par `BucketOracleIT` avec une JVM de test en Europe/Paris).
19. **Organisation du stockage** (ADR-0015 §7) : le chemin d'un blob est calculé par une stratégie
    (`date` = `année/mois/jour/<uuid>` par défaut, `hashed`, `flat`, extensible), configurable par instance
    (`ostore.storage.drivers.<id>.layout`) ou imposée par le driver, et **stocké en base** (`BLOB_PATH`).
20. **Transactions** (ADR-0016) : création, copie **et** remplacement acceptent `X-OStore-Transaction-Id`
    (rejoindre) ou `X-OStore-Pending-Ttl` (transaction implicite) ; commit/rollback idempotents ; TTL 15 min par
    défaut, 24 h max ; toute écriture transactionnelle verrouille la transaction (`FOR UPDATE`) via le port `UnitOfWork`,
    remplacement et suppression verrouillent aussi la ligne de l'objet visé ; une erreur ne cite jamais l'id d'une
    transaction.
21. **Console d'administration** (ADR-0017) : SPA **Svelte 5** (SvelteKit, `adapter-static` en mode SPA, sans rendu
    serveur) dans le module `ostore-console`, embarquée dans le jar et servie sous `/console`, cliente de la seule API
    publique (client TypeScript généré depuis l'OpenAPI), désactivable (`ostore.console.enabled`, `false` par défaut).
    Composants façon shadcn (shadcn-svelte + Bits UI + Tailwind, code dans le dépôt), **pas de PrimeVue** ;
    dépendances front embarquées sous licence MIT, ISC, Apache 2.0 ou BSD ; outils de build seuls : autre licence
    permissive compatible Apache 2.0 admise (ADR-0017).
22. **Superpowers** : le développement est conduit avec les skills Superpowers (cadrage, plan, TDD, débogage
    méthodique, revue de code, vérification avant de conclure, sous-agents pour les étapes indépendantes).
    Les directives ci-dessus priment : le TDD passe par les TI traversants (ADR-0011), un worktree n'est qu'une
    branche de moins d'un jour (ADR-0012). Détail : [workflow.md](docs/conventions/workflow.md#superpowers).

## Skills projet (`.claude/skills/`)

| Skill | Quand l'utiliser |
|---|---|
| `task-workflow` | Démarrer / clôturer une tâche, commit et push en trunk-based |
| `integration-test` | Écrire un TI traversant lisible (stratégie de tests par défaut) |
| `db-migration` | Toute évolution de schéma, en parallèle PostgreSQL + Oracle |
| `new-adr` | Tout choix structurant ou option tranchée |
| `add-directive` | Toute consigne durable de l'utilisateur |
| `new-storage-driver` | Ajouter un backend de stockage |

## Commandes

Sous Windows, utiliser `mvnw.cmd` (PowerShell) ; le Git Bash local n'a ni `sed` ni `grep`.

| Action | Commande |
|---|---|
| Build complet + tests | `./mvnw -B verify` |
| Un module et ses dépendances | `./mvnw -B verify -pl ostore-server -am` (toujours `-am`, sinon un jar obsolète du contrat est utilisé) |
| Formater + en-têtes de licence | `./mvnw -B spotless:apply` |
| Lancer l'application | `./mvnw -B spring-boot:run -pl ostore-server` |
| Rendre les migrations en SQL (hors ligne, sans base) | `java -jar ostore-server/target/ostore-server-*.jar render-sql --vendor postgresql\|oracle [--from <version>] [--output <fichier>]` ; `--help` liste les options |
| Régénérer la spécification OpenAPI de la console (après un changement du contrat) | `OSTORE_OPENAPI_UPDATE=true ./mvnw -B verify -pl ostore-server -am -Dit.test=OpenApiIT -Dfailsafe.failIfNoSpecifiedTests=false -Dskip.installnodenpm -Dskip.npm` ; en PowerShell, `$env:OSTORE_OPENAPI_UPDATE='true'; .\mvnw.cmd …; Remove-Item Env:OSTORE_OPENAPI_UPDATE` (variable laissée définie : le test réécrit la copie au lieu de la comparer) |
| Journal des modifications (git-cliff, sans l'installer) | `docker run --rm -v "$PWD":/app -w /app ghcr.io/orhun/git-cliff/git-cliff@sha256:1e696a381a1b0366bb6ccbb6bd4e50e73473fda88eab3a757b95e0d0d66c9531 --tag v<version> --unreleased --prepend CHANGELOG.md` (image épinglée, aussi dans `cliff.toml`) |
| Publier une release | tag `vX.Y.Z` sur `main` poussé à la main ; essai : Actions → Release → Run workflow. Procédure : [docs/guide/releases.md](docs/guide/releases.md) |
| Construire sans le front de la console | ajouter `-Dskip.installnodenpm -Dskip.npm` |
| Console : typage et tests unitaires seuls | dans `ostore-console/src/main/frontend` : `npm run check` (svelte-check) et `npm run test` (Vitest) |
| Console : ajouter un composant shadcn-svelte | dans le même dossier : `npx shadcn-svelte@latest add <composant> --yes --no-deps-install`, puis `npm install` ; vérifier que `package-lock.json` ne cite que `registry.npmjs.org` |

**Docker doit tourner** (Docker Desktop sous Windows) : les TI démarrent PostgreSQL 18 et Oracle Free 23
via Testcontainers. Le premier démarrage d'Oracle télécharge environ 1,5 Go.

Le build échoue si : format ou en-tête de licence incorrect (Spotless), règle d'architecture violée
(ArchUnit), Java < 25 ou Maven < 3.9 (Enforcer). Les `package-info.java` reçoivent l'en-tête de
licence **à la main** (Spotless les ignore).

Coordonnées Maven : `io.github.doriangrelu:ostore-*`, package racine `io.github.doriangrelu.ostore`.
Dépôt : `git@github.com:doriangrelu/ostore.git`.

## Points d'attention

- **Gros fichiers (plusieurs Go)** : jamais de fichier entier en mémoire, streaming de bout en bout
  (`InputStream`), ni `byte[]` ni `MultipartFile` pour les contenus ; mémoire bornée vérifiée par test.
  Taille bornée par `ostore.limits.max-object-size` (`413` avant écriture) ; au-delà d'un seuil, le driver S3
  passe en multipart natif (ADR-0018).
- **Contenu servi** toujours en `attachment`, avec `nosniff` et CSP `sandbox` : jamais affiché par le
  navigateur sur l'origine de l'API et de la console (ADR-0015 §3).
- Transactions prolongeables (`/extend`) dans la limite de `max-ttl` (ADR-0006).
- Migrations exécutables par l'application **ou** rendues en SQL (`render-sql`) pour être appliquées à part ; dans ce cas
  l'application démarre avec `ostore.database.migrate=false`, qui valide le schéma sans le modifier (ADR-0005).
- La base est la source de vérité ; le stockage physique est nettoyé de façon asynchrone et idempotente.
- Tout job doit être sûr en cluster : `FOR UPDATE SKIP LOCKED` ou réservation par mise à jour conditionnelle,
  sans I/O de stockage sous transaction SQL ; un blob neuf est couvert par une intention de purge (ADR-0006).
