# Console d'administration

Interface web pour consulter et administrer les buckets, les objets et les transactions d'une instance OStore
([ADR-0017](adr/0017-admin-console.md)). C'est une application Svelte servie par OStore lui-même, sous `/console`,
qui n'appelle que l'API publique `/api/v1` : tout ce qu'elle fait, un client de l'API peut le faire.

> ⚠️ **Sécurité.** La connexion à la console (code d'autorisation OIDC, [ADR-0008](adr/0008-api-authentication.md) §4)
> arrive avec T5.4 : d'ici là, la console ne fonctionne que sécurité coupée (`ostore.security.enabled=false`, écoute sur
> `127.0.0.1`). Elle est **désactivée par défaut** ; ne l'activer qu'en développement : quiconque l'atteint peut lire,
> remplacer et supprimer tous les objets.

## Activer la console

```yaml
ostore:
  console:
    enabled: true
```

ou, au lancement : `--ostore.console.enabled=true`. La console est alors servie sur
`http://127.0.0.1:8080/console/` ; désactivée, `/console/**` répond `404`.

Le module `ostore-console` peut aussi être retiré de la distribution : sans lui, la console n'existe pas.

## Écrans

| Écran | Contenu |
|---|---|
| Tableau de bord | Nombre de buckets, de transactions ouvertes et proches de l'échéance, prochaines échéances, volume par bucket et par driver ; actualisé toutes les 30 s |
| Buckets | Liste avec le driver de chacun, création (choix du driver, de la stratégie de chemins et de l'emplacement), suppression ; détail avec driver, nombre d'objets et volume, réglages de stockage modifiables (blobs existants laissés en place, tous déplacés en tâche de fond, ou déplacés au fil des lectures ; progression et relance des échecs), objets filtrés par nom |
| Objets | Détail et métadonnées, emplacement du blob (driver, chemin enregistré, adresse sur le support, révision ; signalé s'il suit d'anciens réglages), dépôt en flux, téléchargement (toujours en pièce jointe), remplacement, copie, suppression |
| Transactions | Liste filtrée par statut, référence et échéance ; détail et objets ; validation, abandon, prolongation |
| Drivers | Instances configurées : description, type, stratégie de chemins, réglages non secrets (jamais les identifiants), buckets qui les utilisent |

Toute action définitive passe par une confirmation. L'interface existe en anglais et en français, en thème clair ou
sombre (celui du système par défaut).

## Développer la console

Les sources sont dans `ostore-console/src/main/frontend` (SvelteKit en mode SPA, TypeScript, Tailwind CSS,
composants shadcn-svelte copiés dans `src/lib/components/ui`).

Le build Maven installe un Node **local au projet** (`ostore-console/target/node`) : aucun Node n'est requis pour
construire OStore. Pour le mode développement, utiliser un Node 22 du poste, ou celui du build.

1. Lancer OStore en local (`./mvnw -B spring-boot:run -pl ostore-server`), la console n'a pas besoin d'y être
   activée.
2. Dans `ostore-console/src/main/frontend` : `npm ci` puis `npm run dev`.
3. Ouvrir `http://localhost:5173/console/` : le serveur de Vite recharge la page à chaque modification et relaie
   `/api` vers `http://127.0.0.1:8080`.

| Besoin | Commande (dans `ostore-console/src/main/frontend`) |
|---|---|
| Typage (svelte-check) | `npm run check` |
| Tests unitaires des règles pures (Vitest) | `npm run test` |
| Build des fichiers statiques | `npm run build` (vers `ostore-console/target/classes/ostore-console`) |
| Ajouter un composant shadcn-svelte | `npx shadcn-svelte@latest add <composant> --yes --no-deps-install`, puis `npm install` |

Le client TypeScript est généré depuis `openapi/ostore.json`, copie de la spécification OpenAPI du contrat. Après
un changement du contrat, la régénérer : voir « Commandes » dans `CLAUDE.md` ; le test `OpenApiIT` échoue tant
qu'elle n'est pas à jour.

Les dépendances du front sont sous licence MIT, ISC, Apache 2.0 ou BSD ; les outils qui ne servent qu'au build
peuvent avoir une autre licence permissive ou la MPL-2.0 (ADR-0017 §1).
