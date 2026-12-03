/** Droits d'un administrateur, tels que les donne `GET /api/v1/me` (ADR-0008 §3). */
export type Right = 'READ' | 'WRITE' | 'ADMIN';

/** Du plus faible au plus fort : un droit donne aussi ceux qui le précèdent, comme côté serveur. */
const ORDER: readonly Right[] = ['READ', 'WRITE', 'ADMIN'];

/**
 * Vrai si les droits détenus permettent le droit demandé. Sert seulement à masquer des actions : l'API reste seule
 * juge (ADR-0008 §4).
 */
export function allows(held: readonly Right[], needed: Right): boolean {
  const level = ORDER.indexOf(needed);
  return held.some((right) => ORDER.indexOf(right) >= level);
}
