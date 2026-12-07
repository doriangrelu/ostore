#!/usr/bin/env bash
# Contrôles d'une release, avant tout build (.github/workflows/release.yml, job « prepare ») :
#   - la version du tag vX.Y.Z est celle du pom sans « -SNAPSHOT » (v0.1.0 <-> 0.1.0-SNAPSHOT) ;
#   - le commit publié est atteignable depuis main ;
#   - hors essai, la release part d'un tag (jamais d'une branche).
# En essai sans tag, la version est celle du pom sans « -SNAPSHOT » et les mêmes contrôles s'appliquent.
#
# Entrées (variables d'environnement) :
#   RELEASE_TAG  tag poussé (v0.1.0) ; vide en essai depuis une branche
#   RELEASE_SHA  commit à publier (défaut : HEAD)
#   DRY_RUN      « true » pour un essai (défaut : false)
#   MAIN_REF     référence de main (défaut : origin/main)
#   POM_FILE     pom racine (défaut : pom.xml)
# Sortie : « version=<X.Y.Z> » sur la sortie standard et dans $GITHUB_OUTPUT s'il est défini.
set -euo pipefail

tag="${RELEASE_TAG:-}"
sha="${RELEASE_SHA:-HEAD}"
dry_run="${DRY_RUN:-false}"
main_ref="${MAIN_REF:-origin/main}"
pom="${POM_FILE:-pom.xml}"

fail() {
    echo "::error::$*" >&2
    exit 1
}

# Version du projet : premier <version> hors du bloc <parent>.
pom_version=$(awk '
    /<parent>/ { in_parent = 1 }
    /<\/parent>/ { in_parent = 0; next }
    !in_parent && /<version>/ { gsub(/.*<version>|<\/version>.*/, ""); print; exit }
' "$pom")
[ -n "$pom_version" ] || fail "No project version found in $pom"

if [ -n "$tag" ]; then
    [[ "$tag" =~ ^v[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$ ]] \
        || fail "Tag $tag is not a release tag (expected vX.Y.Z)"
    version="${tag#v}"
elif [ "$dry_run" = "true" ]; then
    version="${pom_version%-SNAPSHOT}"
else
    fail "A release is published only from a tag vX.Y.Z; run a dry run to rehearse it from a branch"
fi

[ "$pom_version" = "$version-SNAPSHOT" ] \
    || fail "Tag v$version does not match the pom version $pom_version (expected $version-SNAPSHOT)"

git merge-base --is-ancestor "$sha" "$main_ref" \
    || fail "Commit $sha is not on $main_ref: a release is published only from main"

echo "version=$version"
if [ -n "${GITHUB_OUTPUT:-}" ]; then
    echo "version=$version" >> "$GITHUB_OUTPUT"
fi
