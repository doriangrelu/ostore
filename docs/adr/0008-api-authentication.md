# ADR-0008 — Authentification de l'API et de la console

- Statut : **Accepté** (validé par l'utilisateur le 2026-12-03). Historique : reporté au jalon M5 (choix utilisateur, 2026-09-25) ; révisé par
  ADR-0014 (plus d'API S3, donc plus de SigV4 : seule l'API JSON est à protéger) ; options tranchées par l'utilisateur
  le 2026-12-03 : OAuth2 au choix JWT ou jeton opaque, connexion de la console par code d'autorisation côté serveur,
  droits globaux tirés d'un claim configurable, console en session avec CSRF, sécurité active par défaut et
  désactivable, écoute ouverte quand elle est active, TI avec un vrai Keycloak (Testcontainers). Révisé le
  2026-12-04 (choix utilisateur, T5.6) : transactions partagées entre appelants, acteurs tracés (§5).

## Contexte
Jusqu'ici, l'API et la console ne sont pas authentifiées : OStore n'écoute que sur `127.0.0.1` et la console est
désactivée par défaut (ADR-0017). Le jalon M5 doit permettre d'exposer OStore à d'autres services et à des
administrateurs, sans passerelle obligatoire.

Les appelants sont des services (dépôt de pièces, validation des transactions) ; les administrateurs passent par la
console. Les déploiements visés disposent d'un fournisseur OIDC (Keycloak, Entra ID…), qui émet selon les cas des
jetons JWT ou des jetons opaques à vérifier par introspection.

## Options
| Option | + | − |
|---|---|---|
| **OAuth2 Resource Server, JWT ou opaque au choix** (retenue) | Standard entre services, s'adapte au fournisseur, droits par appelant | Un fournisseur OIDC est nécessaire |
| Clés d'API statiques | Simple | Ni rotation ni délégation, pas de SSO pour la console |
| mTLS | Robuste en réseau interne | Lourd à exploiter |
| Aucune (passerelle en amont) | Rien à coder | Aucune protection si OStore est joignable directement |

Pour la console : **connexion OIDC côté serveur** (retenue : le jeton ne quitte jamais le serveur, session HttpOnly)
plutôt qu'un jeton obtenu par la SPA (exposé au JavaScript) ou un compte local (un secret de plus).

## Décision

### 1. Activation et écoute
- `ostore.security.enabled` : `true` par défaut. À `false`, tout est ouvert comme avant, avec un avertissement au
  démarrage ; réservé au développement et à la démonstration.
- `server.address` par défaut : aucune adresse imposée quand la sécurité est active (toutes les interfaces, IPv4 et
  IPv6 ; précisé le 2026-12-03 à la revue, `0.0.0.0` excluait IPv6), `127.0.0.1` quand elle est coupée. Une
  valeur explicite de l'exploitant l'emporte toujours.
- Sécurité active mais mal configurée (ni issuer ni URI requise du mode choisi) : le démarrage échoue avec un message
  clair, jamais un repli silencieux vers l'API ouverte.

### 2. Appelants : OAuth2 Resource Server (Spring Security)
- `ostore.security.token-type` : `jwt` (défaut) ou `opaque`.
- Réglages de Spring Boot, sans propriété maison en double :
  - `jwt` : `spring.security.oauth2.resourceserver.jwt.issuer-uri` (ou `jwk-set-uri`), `audiences` facultatif ;
  - `opaque` : `spring.security.oauth2.resourceserver.opaquetoken.introspection-uri`, `client-id`, `client-secret`.
- Jeton en `Authorization: Bearer`. Sans jeton ou jeton invalide : `401` ; droit insuffisant : `403`. Les deux au
  format `ProblemDetail` (codes `UNAUTHENTICATED`, `ACCESS_DENIED`), avec l'en-tête `WWW-Authenticate` standard.
- Pas de session pour un appelant porteur d'un jeton (sans état).

### 3. Droits globaux
- Trois droits, cumulatifs (administration ⊃ écriture ⊃ lecture) :

| Droit | Autorise |
|---|---|
| lecture | les `GET` de buckets, objets, contenus et transactions |
| écriture | dépôt, remplacement, copie et suppression d'objets ; ouverture, validation, annulation et prolongation de transactions |
| administration | création et suppression de buckets, réglages de stockage et migrations ; drivers, stratégies et emplacement du blob d'un objet (chemins et endpoints du serveur : informations d'exploitation) |

- Tirés d'un claim du jeton, même règle en JWT et en introspection :
  - `ostore.security.authorities.claim` : chemin du claim, `scope` par défaut (liste séparée par des espaces ou
    tableau) ; par exemple `realm_access.roles` pour Keycloak ;
  - `ostore.security.authorities.read|write|admin` : valeurs attendues, `ostore.read`, `ostore.write`,
    `ostore.admin` par défaut.
- Contrôle par route (méthode HTTP + chemin de `ApiPaths`), centralisé dans la configuration de sécurité ; le domaine
  et les cas d'usage n'en savent rien.
- `GET /api/v1/me` (lecture non requise, authentification seule) : nom de l'appelant et droits reconnus, pour le
  diagnostic d'un jeton et pour la console.
- Restent publics : la description OpenAPI (`/v3/api-docs`, pas de secret), et la console statique quand elle est
  activée (la SPA, pas ses données).

### 4. Console : code d'autorisation côté serveur
- Quand la console est activée et la sécurité active, la connexion se fait par `oauth2Login` (code d'autorisation +
  PKCE) avec l'enregistrement `spring.security.oauth2.client.registration.ostore-console` (et son `provider`). Sans cet
  enregistrement, le démarrage échoue.
- Session serveur (cookie HttpOnly, `SameSite=Lax`), le jeton d'accès reste sur le serveur. Les droits de la session
  sont tirés du jeton de l'administrateur avec la même règle qu'au §3.
- La console appelle `/api/**` avec sa session : accepté uniquement avec le jeton CSRF (cookie `XSRF-TOKEN` renvoyé
  dans l'en-tête `X-XSRF-TOKEN`). Un appel porteur d'un `Bearer` n'utilise ni session ni CSRF.
- Session expirée : l'API répond `401`, la console renvoie vers la connexion. Déconnexion : `POST /console/logout`,
  avec déconnexion auprès du fournisseur (RP-initiated logout) s'il la propose.
- La console masque les actions que les droits de l'administrateur n'autorisent pas (`GET /api/v1/me`) ; l'API reste
  seule juge.
- Précisions de l'utilisateur (2026-12-03, T5.4) :
  - les droits de la session viennent du **jeton d'accès**, vérifié par le vérificateur configuré pour l'API
    (signature ou introspection), jamais de l'ID token ; refusé, la connexion échoue ;
  - les fichiers de la console restent publics (ils ne contiennent aucune donnée) : sur un `401` de l'API, la console
    va elle-même sur `/oauth2/authorization/ostore-console` ; un échec de connexion répond `401`, sans redirection qui
    bouclerait ;
  - la session dure `server.servlet.session.timeout` d'inactivité (30 min par défaut) ; les droits sont fixés à la
    connexion, un changement de droits vaut à la connexion suivante.
- `POST /console/logout` (jeton CSRF exigé) répond `200 {"redirect": "<adresse>"}` plutôt qu'une redirection : la
  console se déconnecte par `fetch`, qui ne suit pas une redirection vers le fournisseur ; elle navigue vers l'adresse
  reçue (déconnexion du fournisseur avec retour sur `/console/`, ou `/console/` sans elle).
- Les appels porteurs d'un jeton `Bearer` ont leur propre chaîne de sécurité, sans état : ils ne lisent jamais la
  session, n'en reçoivent pas les droits et ne reçoivent ni cookie de session ni `XSRF-TOKEN` (revue de T5.4,
  2026-12-03). Un appel anonyme ne crée pas de session.

### 5. Transactions partagées, acteurs tracés
- Une transaction est **partagée par conception** : un service y dépose, un autre la valide ou l'abandonne. Aucune
  opération n'est réservée à celui qui l'a ouverte ; le droit d'écriture suffit (§3). Décision de l'utilisateur,
  2026-12-04.
- OStore **trace** qui l'a ouverte, qui l'a close (validation ou annulation) et qui l'a prolongée en dernier : le
  sujet du jeton (`sub`, nom de l'authentification) et le nom lisible du moment (`preferred_username`, sinon le
  sujet ; même règle que `GET /api/v1/me`). Une expiration n'a pas d'acteur ; sécurité coupée, rien n'est tracé.
- Les cas d'usage reçoivent l'appelant par un port (`CurrentActor`) pour l'enregistrer, sans contrôler de droit :
  le contrôle reste par route (§3).
- Exposé dans les réponses de transaction (`openedBy`, `closedBy`, `lastExtendedBy`) et dans la console.

### 6. Tests
- TI traversants (ADR-0011) contre un **Keycloak en Testcontainers** (directive de l'utilisateur, 2026-12-03) : un
  realm de test importé, des clients pour un appelant par droit, l'introspection et la console.
- Scénarios : sans jeton `401`, jeton d'un autre émetteur `401`, droits insuffisants `403`, chaque droit sur ses
  routes, mode JWT et mode opaque, `GET /api/v1/me`, connexion de la console et appel avec session sans CSRF refusé,
  sécurité coupée = comportement actuel.
- Les scénarios métier existants s'exécutent avec la sécurité coupée ; le client de test sait ajouter un jeton.

## Conséquences
- Dépendances : `spring-boot-starter-security`, `-oauth2-resource-server`, `-oauth2-client` ; en test, le module
  Testcontainers pour Keycloak (version à justifier dans le `pom.xml`, non gérée par Spring Boot).
- Contrat : `GET /api/v1/me`, codes `UNAUTHENTICATED` et `ACCESS_DENIED`, réponses `401` et `403` documentées sur
  chaque opération, schéma de sécurité OpenAPI `bearer`.
- Sessions de la console en mémoire : en cluster, un administrateur doit rester sur la même instance (affinité de
  session) ; une session partagée (Spring Session JDBC) pourra venir ensuite.
- Les avertissements des ADR-0017 et ADR-0019 (console et page Drivers acceptables tant qu'elles restent locales)
  sont levés quand la sécurité est active : la page Drivers et l'emplacement des blobs sont réservés à
  l'administration (décision du 2026-12-03).
- L'image Docker et le guide de démarrage décrivent la configuration minimale (issuer et client de la console).
- Découpage : T5.2 à T5.5 (backlog).
