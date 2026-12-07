# Intégration continue et qualimétrie

## Pipelines GitHub Actions

| Workflow | Déclencheur | Contenu |
|---|---|---|
| [ci.yml](../../.github/workflows/ci.yml) — job `build` | push `main`, PR | `./mvnw verify` (format, licence, Enforcer, ArchUnit, tests, JaCoCo), rapport de tests, commentaire de couverture sur PR, analyse SonarCloud, archivage des rapports |
| [ci.yml](../../.github/workflows/ci.yml) — job `dependency-review` | PR | Refuse les dépendances ajoutées avec vulnérabilité ≥ *high* ou licence incompatible Apache 2.0 (GPL/AGPL) |
| [codeql.yml](../../.github/workflows/codeql.yml) | push `main`, PR, hebdomadaire | Analyse de sécurité statique CodeQL (`security-and-quality`) |
| [docker.yml](../../.github/workflows/docker.yml) | push `main`, manuel, appelé par la release | Construit le jar (ou reprend celui de la release, dont il affiche la somme SHA-256), puis publie l'image multi-architecture (amd64, arm64) dans `ghcr.io/<propriétaire>/ostore` : `edge` et `sha-…` pour `main`, `x.y.z` et `x.y` pour une release (`x`, `latest` à partir de la 1.0 ; `push: false` valide sans publier). Aucun secret à créer : `GITHUB_TOKEN` avec `packages: write`. Voir [déploiement](../guide/deploiement.md) |
| [release.yml](../../.github/workflows/release.yml) | tag `vX.Y.Z`, manuel (essai) | Vérifie le tag (version du pom, commit sur `main`), construit et vérifie tout (`./mvnw verify`), produit jar, somme SHA-256, SQL PostgreSQL et Oracle et contrat OpenAPI, génère les notes (git-cliff), appelle `docker.yml` pour l'image, crée la release GitHub (`prerelease` en 0.x). L'essai construit tout sans rien publier. Voir [publier une release](../guide/releases.md) |
| [dependabot.yml](../../.github/dependabot.yml) | hebdomadaire | PR de mise à jour Maven, npm (console) et Actions, groupées, préfixes Conventional Commits |

## Bonnes pratiques appliquées
- **Actions épinglées par SHA** (commentaire `# vX.Y.Z`) : protection contre la réécriture d'un tag ;
  Dependabot maintient les SHA à jour.
- **Permissions minimales** : `contents: read` par défaut, élargies job par job.
- **Même commande en local et en CI** : `./mvnw -B -ntp verify`. La CI ne contient aucune règle
  qualité propre : tout est dans le POM.
- Annulation des exécutions obsolètes d'une même branche (`concurrency`).
- **Caches** : dépôt Maven (`setup-java`), qui contient aussi le Node téléchargé par `frontend-maven-plugin`, et
  cache npm de la console (`~/.npm`, clé sur `package-lock.json`) ; le build de la console reste le même
  qu'en local (`npm ci` lancé par Maven).

## Activer SonarCloud (action manuelle du mainteneur)
1. Se connecter à <https://sonarcloud.io> avec GitHub et importer le dépôt `doriangrelu/ostore`
   (organisation `doriangrelu`, clé projet `doriangrelu_ostore` — sinon ajuster les propriétés
   `sonar.*` du POM parent).
2. Dans SonarCloud, **désactiver l'« Automatic Analysis »** (incompatible avec l'analyse CI).
3. Générer un jeton et l'ajouter au dépôt GitHub : *Settings → Secrets and variables → Actions →
   New repository secret* `SONAR_TOKEN`.
4. Le job `build` lance alors l'analyse à chaque push et PR (couverture JaCoCo incluse).

Sans ce secret, l'étape Sonar est simplement ignorée : la CI reste verte.

## Seuils
La couverture **fusionne tests unitaires et TI** (ADR-0011). C'est un indicateur, pas un objectif :
un seuil global modéré et la Quality Gate Sonar seront fixés au jalon M1, une fois les premiers TI
traversants en place.
