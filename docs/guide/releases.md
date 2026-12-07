# Publier une release

Une release d'OStore se déclenche en poussant un tag `vX.Y.Z` ; le workflow
[`release.yml`](../../.github/workflows/release.yml) fait le reste. Ce guide s'adresse au mainteneur. Le versionnement
est celui de [SemVer](https://semver.org/lang/fr/) ; tant que la version est en 0.x, l'API peut changer d'une version à
l'autre et la release est marquée « préversion » sur GitHub.

OStore ne publie pas d'artefacts Maven : une release est un **jar exécutable**, le **SQL du schéma** pour PostgreSQL et
Oracle, le **contrat OpenAPI**, une **somme SHA-256** et l'**image Docker** `ghcr.io/doriangrelu/ostore:<version>`.

## Préparer

1. `main` est à jour et **verte** (CI et `Docker` sur le dernier commit). Le tag doit désigner un commit de `main` :
   le workflow refuse un autre commit.
2. La version du `pom.xml` est celle à publier avec le suffixe `-SNAPSHOT` : le tag `v0.1.0` exige `0.1.0-SNAPSHOT`.
   Le workflow fixe lui-même la version `0.1.0` le temps du build ; il ne commite rien.
3. Régénérer `CHANGELOG.md` (voir ci-dessous) et, si la version mérite une introduction, rédiger
   `docs/releases/v<version>.md` : le workflow la place en tête des notes de la release.

### Régénérer le journal des modifications

`CHANGELOG.md` est produit par [git-cliff](https://git-cliff.org) d'après [`cliff.toml`](../../cliff.toml) et les
Conventional Commits. Sans installer git-cliff, avec l'image officielle épinglée (adapter le chemin sous PowerShell) :

```bash
alias git-cliff='docker run --rm -v "$PWD":/app -w /app ghcr.io/orhun/git-cliff/git-cliff@sha256:1e696a381a1b0366bb6ccbb6bd4e50e73473fda88eab3a757b95e0d0d66c9531'
```

- **Version suivante** : ajouter sa section en tête, sans toucher aux précédentes ni à l'en-tête :

  ```bash
  git-cliff --tag v<version> --unreleased --prepend CHANGELOG.md
  ```

- **v0.1.0** : le journal commence par une introduction rédigée, que `git cliff -o CHANGELOG.md` écraserait. Le
  fichier commité est un instantané, à la date de sa génération : juste avant le tag, regénérer les groupes de commits
  en gardant l'introduction, puis corriger la date de l'intitulé `## [0.1.0] - AAAA-MM-JJ` :

  ```bash
  git-cliff --tag v0.1.0 --unreleased --strip header -o groupes.md
  n=$(grep -n '^### Fonctionnalités' CHANGELOG.md | cut -d: -f1)
  head -n $((n-1)) CHANGELOG.md > CHANGELOG.new
  sed -n '/^### /,$p' groupes.md >> CHANGELOG.new
  mv CHANGELOG.new CHANGELOG.md && rm groupes.md
  ```

Commiter ensuite (`docs(release): changelog for <version>`) et attendre que la CI de ce commit soit verte.

## Faire un essai

Le workflow s'éprouve sans rien publier : sur GitHub, **Actions → Release → Run workflow** sur la branche `main`, case
**Essai** cochée (par défaut). L'essai suit le chemin d'un tag, avec la version du `pom.xml` sans `-SNAPSHOT` :
vérification complète, cinq fichiers, notes, image construite pour les deux plateformes **sans être poussée**. Il ne
crée ni release ni tag. Les fichiers (`release-files`) et les notes (`release-notes`) sont téléchargeables dans les
artefacts du run : les relire avant de taguer. Un lancement manuel **sans** essai n'est accepté que sur un tag.

## Taguer et pousser

Le tag est annoté et se pousse à la main, sur `origin` et sur tout miroir que le mainteneur tient à jour :

```bash
git tag -a v<version> -m "OStore <version>"
git push origin v<version>
git push <miroir> v<version>        # si un miroir existe
```

Le push du tag sur `origin` lance le workflow.

## Ce que fait le workflow

| Job | Rôle |
|---|---|
| `prepare` | Vérifie que le tag a la forme `vX.Y.Z`, qu'il correspond au `pom.xml` et que le commit est sur `origin/main` ([script](../../.github/scripts/check-release-version.sh)) |
| `build` | Fixe la version, lance `./mvnw verify` (tests Oracle compris, comme la CI), puis produit les fichiers de la release |
| `notes` | Génère avec git-cliff les modifications depuis la version précédente, précédées de `docs/releases/v<version>.md` s'il existe |
| `image` | Appelle [`docker.yml`](../../.github/workflows/docker.yml) : image multi-architecture construite depuis le jar même de la release, poussée sous `<version>` et `<x.y>` (et `latest` à partir de la 1.0) |
| `release` | Crée la release GitHub `OStore <version>` sur le tag poussé, avec les fichiers et les notes ; `prerelease` pour une 0.x ou une version suffixée |

Si la vérification échoue, rien n'est publié : `image` et `release` ne partent pas.

Fichiers joints à la release :

| Fichier | Contenu |
|---|---|
| `ostore-server-<version>.jar` | Application exécutable (`java -jar`) |
| `ostore-server-<version>.jar.sha256` | Somme SHA-256 du jar (`sha256sum -c`) |
| `ostore-schema-postgresql-<version>.sql` | Migrations rendues pour PostgreSQL |
| `ostore-schema-oracle-<version>.sql` | Migrations rendues pour Oracle, terminées par `EXIT` |
| `ostore-openapi-<version>.json` | Contrat OpenAPI de la version |

Les SQL sont ceux de `render-sql` sans option (ni tablespace ni droits) : voir
[appliquer le schéma à part](deploiement.md#appliquer-le-schéma-à-part).

## Après la release

Vérifier la page des releases GitHub (titre, notes, cinq fichiers) et l'image : `docker pull ghcr.io/doriangrelu/ostore:<version>`.

Puis ouvrir la version suivante sur `main` : passer le `pom.xml` en `<suivante>-SNAPSHOT` dans tous les modules
(`./mvnw -B -ntp versions:set -DnewVersion=<suivante>-SNAPSHOT -DgenerateBackupPoms=false`), vérifier que le build
reste vert, commiter `chore(release): start <suivante>` et pousser.

## Une release ratée

La release GitHub est créée en dernier, mais le tag est déjà poussé quand le workflow démarre, et le job `image` pousse
l'image `<version>` avant elle. Un job en échec laisse donc au pire un tag et une image sans release GitHub (rien
n'est publié si l'échec a lieu avant `image`, par exemple en `prepare` ou en `build`).

1. **Relancer d'abord les jobs en échec** du run (Actions → le run → **Re-run failed jobs**) quand l'échec est
   passager (réseau, registre, test instable) : le contenu publié reste celui du tag.
2. Si le **code doit changer** : supprimer la release GitHub (si elle existe) et le tag, **sur chaque dépôt** où il a
   été poussé (`git push origin :refs/tags/v<version>`, idem sur le miroir, puis `git tag -d v<version>` en local) ;
   corriger sur `main` ; retaguer. Le tag ne se déplace jamais : on le supprime puis on le recrée. L'image de la même
   version, si elle avait été poussée, est écrasée par l'exécution suivante.

Une version publiée et utilisée ne se réécrit pas : une correction après coup devient une version de correction
(`<x.y.z+1>`).
