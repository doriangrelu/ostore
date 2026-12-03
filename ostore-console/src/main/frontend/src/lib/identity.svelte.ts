import { api } from '$lib/api/client';
import { loginBlocked, loginSucceeded } from '$lib/login';
import { allows, type Right } from '$lib/rights';

/**
 * Administrateur de la console et ses droits, lus une fois dans `GET /api/v1/me` (ADR-0008 §3). Sécurité coupée :
 * tous les droits. Les droits ne servent qu'à masquer des actions, l'API reste seule juge.
 */
class Identity {
  name = $state('');
  securityEnabled = $state(false);
  rights = $state<Right[]>([]);
  loaded = $state(false);
  failed = $state(false);
  /** Connexion aboutie, mais la session n'a pas été gardée : relancer ferait boucler la connexion. */
  sessionLost = $state(false);

  /** Charge l'identité ; sans session, le client de l'API mène à la connexion. */
  async load(): Promise<void> {
    const { data, response } = await api.GET('/api/v1/me');
    if (response.status === 401) {
      // La connexion est en cours d'ouverture, sauf si la précédente vient d'échouer à garder la session.
      this.sessionLost = loginBlocked();
      return;
    }
    if (data === undefined) {
      this.failed = true;
      return;
    }
    this.name = data.name ?? '';
    this.securityEnabled = data.securityEnabled ?? false;
    this.rights = data.rights ?? [];
    this.loaded = true;
    loginSucceeded();
  }

  can(right: Right): boolean {
    return allows(this.rights, right);
  }
}

export const identity = new Identity();
