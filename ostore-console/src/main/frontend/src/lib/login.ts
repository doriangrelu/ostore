/** Connexion de la console par code d'autorisation, côté serveur (ADR-0008 §4). */
export const LOGIN_URL = '/oauth2/authorization/ostore-console';

/**
 * Délai sous lequel une nouvelle connexion n'est pas relancée : une connexion qui vient d'aboutir et déjà une réponse
 * `401` veulent dire que la session n'est pas gardée (plusieurs instances sans affinité, cookie refusé). Relancer
 * ferait boucler la console et le fournisseur d'identité.
 */
export const LOGIN_RETRY_DELAY_MS = 10_000;

/** Clé du début de la dernière connexion, dans le stockage de l'onglet. */
const STORAGE_KEY = 'ostore.console.login-started';

/** Vrai si une connexion peut être lancée, d'après le début de la précédente (en millisecondes). */
export function mayStartLogin(lastStart: number | undefined, now: number): boolean {
  return lastStart === undefined || now < lastStart || now - lastStart >= LOGIN_RETRY_DELAY_MS;
}

/** Vrai quand la dernière connexion demandée a été retenue : la session n'est pas gardée. */
let blocked = false;

export function loginBlocked(): boolean {
  return blocked;
}

function lastStart(): number | undefined {
  try {
    const value = Number(sessionStorage.getItem(STORAGE_KEY));
    return Number.isFinite(value) && value > 0 ? value : undefined;
  } catch {
    // Stockage indisponible : pas de garde, la connexion est toujours relancée.
    return undefined;
  }
}

/** Mène à la connexion, sauf si la précédente vient d'être lancée ; alors la connexion est signalée bloquée. */
export function startLogin(): void {
  const now = Date.now();
  blocked = !mayStartLogin(lastStart(), now);
  if (blocked) {
    return;
  }
  try {
    sessionStorage.setItem(STORAGE_KEY, String(now));
  } catch {
    // Stockage indisponible : la connexion part sans garde.
  }
  window.location.assign(LOGIN_URL);
}

/** La session est établie : la prochaine expiration relancera la connexion sans attendre. */
export function loginSucceeded(): void {
  try {
    sessionStorage.removeItem(STORAGE_KEY);
  } catch {
    // Stockage indisponible : rien à effacer.
  }
}
