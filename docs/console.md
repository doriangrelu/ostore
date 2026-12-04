# Console d'administration

Interface web pour consulter et administrer les buckets, les objets et les transactions d'une instance OStore
([ADR-0017](adr/0017-admin-console.md)). C'est une application Svelte servie par OStore lui-même, sous `/console`,
qui n'appelle que l'API publique `/api/v1` : tout ce qu'elle fait, un client de l'API peut le faire.

> ⚠️ **Sécurité.** Sécurité active ([ADR-0008](adr/0008-api-authentication.md)), l'administrateur se connecte à la
> console auprès du fournisseur d'identité (voir « Connexion » ci-dessous) et n'y voit que les actions que ses droits
> permettent. Sécurité coupée, la console est ouverte à quiconque l'atteint : quiconque peut lire, remplacer et
> supprimer tous les objets ; ne la couper qu'en développement (OStore n'écoute alors que sur `127.0.0.1`). La console
> est **désactivée par défaut**.

## Activer la console

```yaml
ostore:
  console:
    enabled: true
```

ou, au lancement : `--ostore.console.enabled=true`. La console est alors servie sur
`http://127.0.0.1:8080/console/` ; désactivée, `/console/**` répond `404`.

Le module `ostore-console` peut aussi être retiré de la distribution : sans lui, la console n'existe pas.

## Connexion

Sécurité active, la console se connecte par code d'autorisation OIDC, avec PKCE ([ADR-0008](adr/0008-api-authentication.md)
§4). Déclarer son client auprès du fournisseur (client confidentiel, flux standard, adresse de retour
`https://<ostore>/login/oauth2/code/ostore-console`, adresse après déconnexion `https://<ostore>/console/`) et
l'enregistrer dans OStore :

```yaml
spring:
  security:
    oauth2:
      client:
        registration:
          ostore-console:
            client-id: ostore-console
            client-secret: ${OSTORE_CONSOLE_SECRET}
            scope: openid,profile
        provider:
          ostore-console:
            issuer-uri: https://idp.example.org/realms/ostore
```

Sans cet enregistrement, OStore refuse de démarrer avec la console activée. Exemple complet, avec un Keycloak et ses
utilisateurs : [Docker Compose](guide/deploiement.md#keycloak-dexemple).

- Les droits de l'administrateur viennent de son **jeton d'accès**, lu comme un jeton reçu par l'API (même claim, mêmes
  valeurs) : le client de la console doit obtenir des jetons qui portent ces droits et, en mode opaque, qui ont le
  client d'introspection d'OStore pour audience.
- La session est gardée par OStore (cookie HttpOnly), le jeton ne va jamais dans le navigateur. Elle prend fin après
  `server.servlet.session.timeout` d'inactivité (30 min par défaut) ; un changement de droits vaut à la connexion
  suivante.
- Les appels de la console à l'API portent le jeton CSRF (cookie `XSRF-TOKEN`, en-tête `X-XSRF-TOKEN`).
- Plusieurs instances d'OStore : la session vit dans l'instance qui a connecté l'administrateur, le répartiteur doit
  donc garder chaque navigateur sur la même instance ([déploiement](guide/deploiement.md#plusieurs-instances)). Une
  connexion qui aboutit sans que la session soit gardée n'est pas relancée en boucle : la console affiche l'erreur.
- Session expirée : la console renvoie vers la connexion. Déconnexion : menu de l'utilisateur, en haut à droite ; elle
  déconnecte aussi du fournisseur s'il le propose.

## En-têtes de sécurité

Les pages de la console portent une politique de contenu (CSP) : scripts limités à ceux d'OStore et au script de
démarrage, dont l'empreinte est calculée à la construction ; appels, images et polices vers OStore seulement ; aucun
objet embarqué. Les styles en ligne restent permis : les composants positionnent leurs éléments par l'attribut `style`.
La politique est dans la page (balise `<meta>`), sauf l'interdiction d'affichage dans un cadre, portée par l'en-tête
avec `X-Frame-Options`, `X-Content-Type-Options` et `Referrer-Policy`.

## Écrans

| Écran | Contenu |
|---|---|
| Tableau de bord | Nombre de buckets, de transactions ouvertes et proches de l'échéance, prochaines échéances, volume par bucket et par driver ; actualisé toutes les 30 s |
| Buckets | Liste avec le driver de chacun, création (choix du driver, de la stratégie de chemins et de l'emplacement), suppression ; détail avec driver, nombre d'objets et volume, réglages de stockage modifiables (blobs existants laissés en place, tous déplacés en tâche de fond, ou déplacés au fil des lectures ; progression et relance des échecs), objets filtrés par nom |
| Objets | Détail et métadonnées, emplacement du blob (driver, chemin enregistré, adresse sur le support, révision ; signalé s'il suit d'anciens réglages), dépôt en flux (en parties au-delà de 100 Mio, voir ci-dessous), téléchargement (toujours en pièce jointe), remplacement, copie, suppression |
| Transactions | Liste filtrée par statut, référence et échéance, avec qui l'a ouverte (sécurité active) ; détail, qui l'a ouverte, prolongée en dernier et close (nom lisible, sujet du jeton au survol), et objets ; validation, abandon, prolongation |
| Drivers | Instances configurées : description, type, stratégie de chemins, réglages non secrets (jamais les identifiants), buckets qui les utilisent |

### Dépôt et remplacement d'un gros fichier

À partir de **100 Mio**, la fenêtre de dépôt ou de remplacement envoie le fichier **en parties** (voir
[Envoi en plusieurs parties](guide/multipart.md)) plutôt qu'en un seul flux :

- parties de 16 Mio, **4 en parallèle** ; chaque partie échouée est renvoyée jusqu'à 3 fois avant de renoncer ;
- une **barre de progression** suit les octets acquittés par le serveur ;
- **Annuler** pendant l'envoi l'abandonne côté serveur (les parties reçues sont supprimées) ; une fois toutes les
  parties envoyées, la finalisation ne s'annule plus : le bouton est désactivé jusqu'à sa fin ;
- si une partie ne passe pas (réseau coupé, par exemple), l'envoi reste ouvert : **Reprendre** ne renvoie que les parties
  absentes du serveur. Le fichier, le nom et les métadonnées sont alors figés. Fermer la fenêtre abandonne l'envoi ;
- sans en-tête de transaction : à la fin, l'objet créé ou au contenu remplacé est **actif** ; pendant l'envoi, un
  remplacement verrouille l'objet et le contenu actuel reste servi ;
- en dessous du seuil, ou si le serveur désactive l'envoi en parties (`501 MULTIPART_DISABLED`), l'envoi reste en un
  seul flux. Le seuil et la taille des parties sont des constantes de la console.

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
