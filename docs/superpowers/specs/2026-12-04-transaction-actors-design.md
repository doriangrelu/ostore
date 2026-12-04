# Qui a agi sur une transaction (T5.6) — conception courte

## Intention

Une transaction est **partagée par conception** : un service y dépose des pièces, un autre la valide ou l'abandonne
(ADR-0008, contexte). Rien n'est donc réservé à celui qui l'a ouverte. Ce qui manque, c'est de **savoir qui a fait
quoi** : qui l'a ouverte, qui l'a close, qui l'a prolongée en dernier, dans l'API et dans la console.

Décisions de l'utilisateur (2026-12-04, formulaires) : pas d'opération réservée ; identité = `sub` du jeton, avec le nom
lisible du moment ; trace dans des colonnes de la transaction.

- **Non-objectifs :** contrôle d'accès par titulaire ; historique complet des prolongations ; trace des écritures
  d'objets (dépôt, remplacement…) ; filtre de la liste par acteur.
- **Anti-objectif :** qu'une trace bloque une action (sécurité coupée, jeton sans `sub`).

## Approches

| Approche | + | − |
|---|---|---|
| **Colonnes de la transaction** (retenue) | Simple, lue avec la transaction, une migration | Seule la dernière prolongation |
| Table d'événements | Historique complet | Nouvelle table et API, plus de code |
| Journaux seulement | Le plus léger | Invisible dans l'API et la console |

## Conception

- **Acteur** (objet valeur du domaine `Actor(sub, name)`) : `sub` = nom de l'authentification (sujet du jeton, JWT,
  introspection ou console) ; `name` = `preferred_username` s'il existe, sinon le `sub` (même règle que `GET /me`).
- **Transaction** : `openedBy`, `closedBy` (validation ou annulation ; vide si expirée, l'expiration n'a pas d'acteur),
  `lastExtendedBy`, chacun facultatif. Sécurité coupée : vides.
- **Application** : un port sortant donne l'acteur courant (`Optional<Actor>`), implémenté en infrastructure depuis le
  contexte de sécurité. Les cas d'usage ouvrir, valider, annuler et prolonger l'enregistrent ; une validation ou une
  annulation sans effet (déjà close) ne change pas l'acteur de clôture.
- **Base** (PostgreSQL et Oracle) : `OPENED_BY_SUB`, `OPENED_BY_NAME`, `CLOSED_BY_SUB`, `CLOSED_BY_NAME`,
  `EXTENDED_BY_SUB`, `EXTENDED_BY_NAME`, facultatives, longueur bornée (255 caractères).
- **API** : `TransactionResponse` et le résumé de liste ajoutent `openedBy`, `closedBy`, `lastExtendedBy`, objets
  `{sub, name}` facultatifs ; contrat et OpenAPI régénérés.
- **Console** : détail d'une transaction (ouverte par, close par, prolongée par) et colonne « Ouverte par » de la liste ;
  le nom affiché, le `sub` au survol.
- **Doc** : ADR-0008 précisé (transactions partagées, acteurs tracés, le domaine reçoit l'acteur sans contrôler les
  droits) ; SECURITY.md et PLAN.md : la « limite connue » disparaît ; TASKS.md : T5.6 reformulée.

## Laissé au réalisateur

Noms exacts des classes et du port ; troncature d'un nom trop long ; disposition dans la console.
