# Politique de sécurité

## Signaler une vulnérabilité

Ne la publiez pas dans une issue. Utilisez le signalement privé de GitHub :
**Security → Report a vulnerability** sur <https://github.com/doriangrelu/ostore/security/advisories/new>.

Décrivez l'impact, la version concernée et, si possible, les étapes pour reproduire. Vous recevrez une réponse dès
que possible ; un correctif est préparé en privé, puis publié avec un avis de sécurité.

## État actuel

OStore est en cours de construction (voir la [roadmap](docs/PLAN.md#5-roadmap-par-tranches-verticales)). Sa sécurité
([ADR-0008](docs/adr/0008-api-authentication.md), [déploiement](docs/guide/deploiement.md#sécurité)) :

- l'API exige un jeton OAuth2 (JWT ou opaque), active par défaut ; trois droits, lecture, écriture et administration,
  lus dans un claim du jeton ;
- la console connecte l'administrateur par code d'autorisation OIDC (PKCE), garde le jeton côté serveur, protège ses
  appels par un jeton CSRF et porte une politique de contenu (CSP) ;
- sécurité coupée (`ostore.security.enabled=false`, développement seulement), OStore n'écoute que sur `127.0.0.1` ;
  la console est désactivée par défaut.

Limite connue, pas une vulnérabilité à signaler : une transaction n'est pas encore rattachée à celui qui l'a ouverte,
tout détenteur du droit d'écriture peut la valider ou l'abandonner (tâche T5.6). Les valeurs de l'exemple Docker
Compose (mots de passe, secrets, Keycloak en mode développement) sont faites pour un essai local, pas pour la
production.

## Versions prises en charge

Aucune version stable n'est encore publiée ; les correctifs de sécurité sont faits sur `main`.

## Mesures en place

- Contenu toujours servi en pièce jointe, avec `nosniff` et une CSP `sandbox` ;
- analyse statique CodeQL à chaque push et chaque semaine, revue des dépendances sur les PR, mises à jour
  automatiques par Dependabot ;
- actions GitHub épinglées par SHA et permissions minimales ([CI](docs/conventions/ci.md)).
