import type { Locale } from './i18n/messages';

/** Unités binaires (puissances de 1024), dans la langue de l'interface. */
const SIZE_UNITS: Record<Locale, readonly string[]> = {
  en: ['B', 'KiB', 'MiB', 'GiB', 'TiB'],
  fr: ['o', 'Kio', 'Mio', 'Gio', 'Tio'],
};

/** Taille lisible : unité binaire la plus grande possible, une décimale au plus. */
export function formatSize(bytes: number, locale: Locale): string {
  const units = SIZE_UNITS[locale];
  let value = bytes;
  let unit = 0;

  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit++;
  }

  const number = new Intl.NumberFormat(locale, { maximumFractionDigits: 1 }).format(value);
  return `${number} ${units[unit]}`;
}

/** Date et heure locales, à la seconde. */
export function formatDateTime(iso: string | undefined, locale: Locale): string {
  if (!iso) {
    return '—';
  }
  return new Intl.DateTimeFormat(locale, { dateStyle: 'medium', timeStyle: 'medium' }).format(new Date(iso));
}
