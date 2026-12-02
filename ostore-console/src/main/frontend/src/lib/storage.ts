/** Longueur maximale d'un emplacement de stockage, celle de sa colonne. */
const MAX_LOCATION_LENGTH = 255;

const SEGMENTS = /^[a-z0-9._-]+(\/[a-z0-9._-]+)*$/;

/**
 * Emplacement relatif accepté par le serveur (ADR-0019 §2) : vide (racine) ou segments [a-z0-9._-] séparés par « / »,
 * sans « . » ni « .. ». Confort de saisie seulement : le serveur reste juge (INVALID_STORAGE_SETTINGS).
 */
export function isValidLocation(location: string): boolean {
  if (location === '') {
    return true;
  }
  if (location.length > MAX_LOCATION_LENGTH || !SEGMENTS.test(location)) {
    return false;
  }
  return location.split('/').every((segment) => segment !== '.' && segment !== '..');
}
