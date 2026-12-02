# Politique de sécurité

## Signaler une vulnérabilité

Ne la publiez pas dans une issue. Utilisez le signalement privé de GitHub :
**Security → Report a vulnerability** sur <https://github.com/doriangrelu/ostore/security/advisories/new>.

Décrivez l'impact, la version concernée et, si possible, les étapes pour reproduire. Vous recevrez une réponse dès
que possible ; un correctif est préparé en privé, puis publié avec un avis de sécurité.

## État actuel

OStore est en cours de construction (voir la [roadmap](docs/PLAN.md#5-roadmap-par-tranches-verticales)).
**L'API et la console ne sont pas authentifiées avant le jalon M5**
([ADR-0008](docs/adr/0008-api-authentication.md)) : c'est une limite connue, pas une vulnérabilité à signaler.
OStore n'écoute que sur `127.0.0.1` par défaut, la console est désactivée par défaut, et il ne doit pas être exposé
hors d'un réseau de confiance ([déploiement](docs/guide/deploiement.md#sécurité)).

## Versions prises en charge

Aucune version stable n'est encore publiée ; les correctifs de sécurité sont faits sur `main`.

## Mesures en place

- Contenu toujours servi en pièce jointe, avec `nosniff` et une CSP `sandbox` ;
- analyse statique CodeQL à chaque push et chaque semaine, revue des dépendances sur les PR, mises à jour
  automatiques par Dependabot ;
- actions GitHub épinglées par SHA et permissions minimales ([CI](docs/conventions/ci.md)).
