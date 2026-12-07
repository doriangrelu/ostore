# Contribuer à OStore

Merci de votre intérêt. Les directives complètes sont dans [CLAUDE.md](CLAUDE.md) et
[docs/conventions/](docs/conventions/workflow.md) ; en voici l'essentiel.

## Prérequis

- JDK 25 ; Maven est fourni par le wrapper (`./mvnw`, jamais le Maven du poste) ;
- Docker, démarré : les tests d'intégration lancent PostgreSQL 18 et Oracle Free 23 avec Testcontainers (le premier
  démarrage d'Oracle télécharge environ 1,5 Go).

Aucun Node n'est à installer : le build télécharge le sien pour la console.

## Construire et tester

```bash
./mvnw -B verify                 # build complet : format, licence, architecture, tests
./mvnw -B spotless:apply         # formater et poser les en-têtes de licence
```

Le build échoue si le format ou l'en-tête de licence est incorrect (Spotless), si une règle d'architecture est
violée (ArchUnit) ou si Java < 25. Détail des commandes : « Commandes » dans [CLAUDE.md](CLAUDE.md).

## Principes

- **Langues** : code, identifiants, logs et commits en **anglais** ; Javadoc, commentaires et documentation en
  **français**.
- **Clean architecture** : le domaine ne dépend d'aucun framework ; un module n'existe que s'il est publié ou
  remplaçable séparément ([ADR-0002](docs/adr/0002-clean-architecture-modules.md)).
- **Tests** ([ADR-0011](docs/adr/0011-test-strategy.md)) : peu de tests d'intégration traversants, simples et
  lisibles ; un test unitaire seulement pour une règle pure. Pas de mock de nos propres classes.
- **Base de données** : tout changement de schéma s'écrit **en parallèle pour PostgreSQL et Oracle**
  ([conventions](docs/conventions/database.md)).
- **Un choix structurant** se consigne dans un [ADR](docs/adr/README.md).

## Workflow

Trunk-based development ([ADR-0012](docs/adr/0012-trunk-based-development.md)) : petits incréments, `main` toujours
verte, fonctionnalité inachevée derrière un feature flag, branches de moins d'un jour.

1. Prendre ou créer une tâche dans [docs/TASKS.md](docs/TASKS.md), avec ses critères de validation.
2. Réaliser par petits incréments, tests écrits avec le code.
3. `./mvnw -B verify` vert avant de proposer le changement.
4. Mettre à jour la documentation touchée (guide, ADR, conventions, README).

## Release

Le mainteneur publie une version en poussant un tag `vX.Y.Z` ; le workflow vérifie, construit et publie le jar, le SQL, le
contrat et l'image Docker. Procédure : [publier une release](docs/guide/releases.md).

## Commits

[Conventional Commits 1.0.0](https://www.conventionalcommits.org/en/v1.0.0/), en anglais :
`<type>(<scope>)!: <description>`, par exemple `feat(contract)!: storage settings of a bucket`. Détail dans
[workflow.md](docs/conventions/workflow.md).

## Licence

En contribuant, vous acceptez que votre contribution soit publiée sous [Apache License 2.0](LICENSE). Chaque fichier
source porte l'en-tête de licence (posé par `spotless:apply`).

## Signaler un problème de sécurité

Pas dans une issue publique : voir [SECURITY.md](SECURITY.md).
