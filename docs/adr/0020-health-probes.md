# ADR-0020 — Sondes de santé (liveness et readiness)

- Statut : **Accepté** (décision de l'utilisateur, 2026-12-07 : même port, base de données seule).

## Contexte
Un orchestrateur (Docker, Kubernetes) ou un répartiteur de charge doit savoir si une instance d'OStore est vivante
et prête à servir, sans jeton ni connexion : une sonde ne sait pas s'authentifier (ADR-0008). Les endpoints ne doivent
rien révéler (ni composant, ni version, ni détail de la base).

## Options
| Option | + | − |
|---|---|---|
| **Même port, base de données seule** (retenue) | Rien à configurer ni à ouvrir ; une instance sans base ne peut rien servir, donc non prête | Le stockage des contenus n'est pas sondé : un driver en panne ne rend pas l'instance non prête |
| Port de gestion séparé, avec sonde du stockage | Sondes hors de l'API publique ; état du stockage visible | Second port à publier et à protéger ; une sonde de stockage par driver, coûteuse (S3) et facilement fausse |

## Décision
- Spring Boot Actuator, **seul `health` exposé** (`management.endpoints.web.exposure.include=health`) sur le port de
  l'API, sans détail ni composant (`show-details: never`, `show-components: never`) : la réponse est `{"status":"UP"}`
  ou `{"status":"DOWN"}` (l'état global y ajoute les noms des groupes de sondes, `groups`). La page de découverte
  `/actuator` est désactivée.
- Sondes : `/actuator/health/liveness` (le processus tourne) et `/actuator/health/readiness` (prête : la base répond,
  groupe `readinessState,db`). `/actuator/health` est l'état global.
- **Publiques** : `/actuator/**` est ouvert dans les deux chaînes de sécurité (API et console), sans jeton, sans
  session et sans redirection vers la connexion, sécurité active ou coupée. Les autres endpoints d'Actuator n'étant pas
  exposés, ils répondent `404` (pas `401`) ; ouvrir toute la branche évite qu'ils ne se distinguent des chemins
  inconnus.
- Image Docker : `HEALTHCHECK` sur la readiness. L'image `eclipse-temurin:25-jre` n'a ni `curl` ni `wget` : la
  requête HTTP est écrite avec `bash` (`/dev/tcp`), sans ajouter de paquet. Même contrôle dans
  `deploy/docker-compose.yml`, lancé par `CMD bash -c` (le `sh` de l'image est dash, sans `/dev/tcp`).

## Conséquences
- Exposer un autre endpoint d'Actuator (métriques, par exemple) demande une nouvelle décision : il serait public avec
  cette règle de sécurité, ou il faudrait la restreindre.
- Le stockage n'est pas sondé : une panne de driver se voit aux erreurs de l'API, pas à la readiness.
- Un conteneur reste « unhealthy » tant que les migrations Flyway du démarrage ne sont pas terminées
  (`start-period` : 40 s dans l'image, 30 s dans la composition).
