# Release open source v0.1.0 (M8) — conception

## Intention

OStore est fonctionnellement complet pour une première version (M0–M7). Il faut pouvoir le **livrer** de façon
reproductible : une version numérotée, une image Docker, des fichiers téléchargeables, des notes de version, et un
processus que n'importe quel mainteneur rejoue en poussant un tag. La première livraison est `v0.1.0`.

Décisions de l'utilisateur (2026-12-07, formulaires) :

- **pas de publication Maven pour v0.1.0** : ni Maven Central ni GitHub Packages ; le contrat, la SPI et les drivers
  restent dans le dépôt (révise la ligne M8 du PLAN, qui prévoyait leur publication) ;
- release déclenchée par un **tag `vX.Y.Z` poussé**, traitée par un workflow ;
- **CHANGELOG généré** depuis les Conventional Commits (git-cliff), avec une introduction rédigée pour v0.1.0 ;
- fichiers joints à la release GitHub : **jar du serveur** (et sa somme SHA-256), **contrat OpenAPI**, **SQL rendu
  complet** PostgreSQL et Oracle.

- **Objectifs :** un tag `v0.1.0` produit, sans intervention, une release GitHub avec notes et fichiers, et l'image
  `ghcr.io/doriangrelu/ostore:0.1.0` ; rien n'est publié si la vérification complète (Oracle compris) échoue ;
  `CONTRIBUTING.md` et un guide « Releases » disent comment faire.
- **Non-objectifs :** artefacts Maven ; SBOM et attestations ; signature des fichiers ; publication automatique sur le
  dépôt miroir (le tag y est poussé à la main, comme les commits) ; politique de support des versions.
- **Anti-objectifs :** une release publiée depuis un code non vérifié ; une image `0.1.0` différente du jar `0.1.0` ;
  une version de tag qui ne correspond pas au pom ; des commits de version automatiques sur `main`.

## Approches

### Déclenchement

| Approche | + | − |
|---|---|---|
| **Tag poussé → workflow** (retenue) | Geste unique et standard ; aucun commit automatique ; rejouable | Le pom doit déjà porter la version ; un tag erroné doit être supprimé à la main |
| Workflow manuel avec version en entrée | Crée tag et commits de version tout seul | Commits du bot sur `main`, droits d'écriture du workflow |
| maven-release-plugin local | Outil connu | Dépend du poste, commits de version, contourne la CI |

### Image Docker

Le workflow `docker.yml` publie déjà l'image sur un tag. Retenu : la publication de l'image d'un tag passe **après**
la vérification et le build du workflow de release (workflow réutilisable appelé par la release), à partir du **même
jar** ; `docker.yml` garde seul l'image `edge` de `main`.

## Conception

### Version

- Le pom porte la **prochaine** version : `0.1.0-SNAPSHOT` aujourd'hui.
- Le workflow refuse un tag dont la version n'est pas celle du pom sans `-SNAPSHOT` (`v0.1.0` ↔ `0.1.0-SNAPSHOT`),
  puis fixe la version `0.1.0` pour le build (sans commit).
- Après la release, un commit ordinaire passe le pom à `0.2.0-SNAPSHOT` (documenté dans le guide).

### Workflow `release.yml` (sur `push` de tags `v*.*.*`)

1. Contrôle tag ↔ pom.
2. Vérification complète **Oracle compris** (`./mvnw -B -ntp verify`), version fixée.
3. Fichiers : `ostore-server-<v>.jar` et `.sha256` ; `ostore-openapi-<v>.json` (le contrat publié dans le dépôt,
   vérifié identique à celui que l'application sert) ; `ostore-schema-postgresql-<v>.sql` et
   `ostore-schema-oracle-<v>.sql` produits par `render-sql` depuis le jar construit (schéma complet, sans tablespace
   ni grants).
4. Image : appel du workflow Docker réutilisable avec le jar construit (tags `0.1.0`, `0.1` ; pas `latest` ni `0`
   en 0.x, règle déjà en place).
5. Release GitHub : titre `OStore <v>`, notes = section de la version produite par git-cliff (précédée, pour v0.1.0,
   de l'introduction rédigée), fichiers joints ; `prerelease` pour une version `0.x`.
- Permissions minimales par job (`contents: write` pour la release, `packages: write` pour l'image) ; actions
  épinglées par SHA comme les workflows existants.

### CHANGELOG

- `cliff.toml` à la racine : groupes par type Conventional Commits (feat, fix, perf, refactor, docs, build/ci…),
  commits `chore`/`test`/`style` regroupés ou omis, liens vers les commits GitHub.
- `CHANGELOG.md` commité, régénéré avant chaque release (commande documentée) ; le workflow génère les notes de la
  version depuis les commits pour ne pas dépendre de ce commit.
- v0.1.0 : introduction rédigée (ce que fait OStore, jalons M0–M7, limites connues) au-dessus de la liste générée.

### Correctif avant la release

- Le SQL Oracle rendu se termine par `EXIT` après `COMMIT;` (constat différé de M7 : SQL*Plus restait à l'invite).

### Doc

- `docs/guide/releases.md` (nouveau) : préparer (CHANGELOG, vérifier `main` vert), taguer, pousser le tag sur
  `origin` **et** le miroir, ce que fait le workflow, passer à la version suivante, que faire d'une release ratée.
- `CONTRIBUTING.md` (section « Release »), `README.md` (installation depuis la release et l'image), PLAN (M8 révisé :
  sans Maven), TASKS (M8), ADR-0012 si le flux trunk-based change (sinon rien), `docs/conventions/ci.md`.

### Validation de v0.1.0

- Le workflow s'éprouve d'abord par `workflow_dispatch` en mode **essai** (tout sauf la publication : ni release ni
  image, fichiers conservés comme artefacts du run) ; le vrai tag `v0.1.0` n'est poussé qu'**après accord explicite
  de l'utilisateur** (publication sortante).

## Précisions (relecture de conception, choix de Claude à vérifier)

- **Version du build** : `versions:set -DnewVersion=<v> -DgenerateBackupPoms=false` dans le workflow (pas de
  versions « CI-friendly ») ; le jar `ostore-server-<v>.jar` est passé en artefact au job de l'image, et le
  `Dockerfile` prend ce jar précis (argument de build, glob actuel conservé par défaut pour `edge`).
- **`docker.yml`** : perd son déclencheur de tags, gagne `workflow_call` (entrées : version, nom de l'artefact du jar,
  `push` vrai/faux) ; `edge` sur `main` inchangé. En essai, l'image multi-architecture est **construite sans être
  poussée**.
- **Essai** (`workflow_dispatch`, entrée `dry-run` vraie par défaut) : version = celle du pom sans `-SNAPSHOT`, même
  chemin qu'un tag, contrôle tag ↔ pom simulé ; fichiers et notes conservés comme artefacts du run, ni release ni
  push d'image.
- **Le tag doit être sur `main`** : le workflow refuse un tag dont le commit n'est pas atteignable depuis
  `origin/main`.
- **Notes** : `git cliff --tag <v> --unreleased --strip all` (l'historique entier pour la première version) ;
  `chore`, `test`, `style` omis, `build`/`ci` regroupés ; l'introduction de v0.1.0 vit dans
  `docs/releases/v0.1.0.md`, que le workflow place en tête des notes s'il existe (une version suivante peut en avoir
  une aussi). git-cliff vient de l'action officielle épinglée par SHA.
- **Contrat** : le fichier publié est `ostore-console/src/main/frontend/openapi/ostore.json` ; `OpenApiIT` vérifie
  déjà qu'il égale celui servi, et la vérification complète du workflow le rejoue : pas de test nouveau.
- **SQL de la release** : `render-sql --vendor postgresql|oracle` sans option (ni tablespace ni grants, déjà le
  comportement par défaut) ; le correctif `EXIT` est fait dans le rendu lui-même (une tâche avant le workflow), donc
  CLI et fichier de release concordent.
- **Oracle sur GitHub** : `ci.yml` exécute déjà `./mvnw verify` avec les TI Oracle sur `ubuntu-latest`, sans secret ;
  la release rejoue la même commande.

## Laissé au réalisateur

Configuration exacte de git-cliff, découpage du workflow en jobs, nom des fichiers d'essai, manière de vérifier que le
contrat publié égale celui servi (test existant ou étape du workflow), découpage en tâches.
