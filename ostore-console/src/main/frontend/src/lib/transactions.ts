/** Fenêtres du filtre « expire dans », en minutes. */
export const EXPIRY_WINDOWS = [15, 60, 24 * 60] as const;

/** Durées proposées pour prolonger une transaction (ISO-8601, comptées à partir de maintenant). */
export const EXTENSION_PRESETS = ['PT15M', 'PT1H', 'PT4H', 'PT24H'] as const;

/** Échéance maximale du filtre : maintenant plus la fenêtre, en instant ISO-8601 (paramètre expiresBefore). */
export function expiresBefore(now: Date, windowMinutes: number): string {
  return new Date(now.getTime() + windowMinutes * 60_000).toISOString();
}

/**
 * Forme d'une durée lue par le serveur (java.time.Duration) : jours, heures, minutes et secondes (neuf décimales au
 * plus, point ou virgule), au moins un ; pas de signe, une prolongation négative n'a pas de sens.
 * Confort de saisie seulement : le serveur reste juge (INVALID_TTL, au-delà de max-ttl notamment).
 */
const ISO_DURATION = /^P(?=\d|T\d)(\d+D)?(T(?=\d)(\d+H)?(\d+M)?(\d+([.,]\d{0,9})?S)?)?$/i;

export function isIsoDuration(text: string): boolean {
  return ISO_DURATION.test(text);
}
