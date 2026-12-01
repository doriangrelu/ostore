/** Métadonnées utilisateur d'un objet : nom → valeur. */
export type Metadata = Record<string, string>;

/** Résultat de la lecture : les métadonnées, ou le numéro (à partir de 1) de la première ligne invalide. */
export type ParsedMetadata = { ok: true; metadata: Metadata } | { ok: false; line: number };

/** Nom accepté par le serveur (ObjectMetadata) : vérifié ici aussi, un caractère hors Latin-1 ferait échouer l'en-tête. */
const NAME = /^[a-z0-9][a-z0-9_-]{0,63}$/;

/**
 * Lit une paire « nom=valeur » par ligne ; les lignes vides sont ignorées. Une ligne sans nom valide, sans valeur ou
 * sans « = », ou un nom en double, est refusée. Confort de saisie seulement : le serveur reste juge (INVALID_METADATA).
 */
export function parseMetadata(text: string): ParsedMetadata {
  const metadata: Metadata = {};
  const lines = text.split('\n');

  for (const [index, raw] of lines.entries()) {
    if (raw.trim() === '') {
      continue;
    }

    const separator = raw.indexOf('=');
    const name = raw.slice(0, Math.max(separator, 0)).trim();
    const value = raw.slice(separator + 1).trim();
    if (separator < 0 || !NAME.test(name) || value === '' || name in metadata) {
      return { ok: false, line: index + 1 };
    }

    metadata[name] = value;
  }

  return { ok: true, metadata };
}

/** Écrit les métadonnées une paire par ligne, pour les modifier. */
export function formatMetadata(metadata: Metadata): string {
  return Object.entries(metadata)
    .map(([name, value]) => `${name}=${value}`)
    .join('\n');
}

/**
 * Valeurs de l'en-tête X-OStore-Meta. Les valeurs sont encodées en pourcentage : une virgule non encodée séparerait
 * l'en-tête en deux valeurs.
 */
export function toMetaHeaders(metadata: Metadata): string[] {
  return Object.entries(metadata).map(([name, value]) => `${name}=${encodeURIComponent(value)}`);
}
