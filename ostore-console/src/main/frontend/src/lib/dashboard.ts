import type { Locale } from './i18n/messages';

/** Taille de la page lue pour compter : au-delà, l'indicateur affiche « 1 000+ » (pas de comptage dans l'API). */
export const COUNT_PAGE_SIZE = 1000;

/** Nombre affiché d'un indicateur : exact sur une dernière page, suivi de « + » quand la page est pleine. */
export function countLabel(found: number, hasMore: boolean, locale: Locale): string {
  const number = new Intl.NumberFormat(locale).format(found);
  return hasMore ? `${number}+` : number;
}

/** Les n transactions dont l'échéance arrive en premier ; une transaction sans échéance passe en dernier. */
export function soonest<T extends { expiresAt?: string }>(transactions: readonly T[], n: number): T[] {
  const time = (transaction: T) =>
    transaction.expiresAt ? Date.parse(transaction.expiresAt) : Number.POSITIVE_INFINITY;
  return [...transactions].sort((a, b) => time(a) - time(b)).slice(0, n);
}

/**
 * Délai jusqu'à une échéance (ou depuis, si elle est passée) : en minutes sous une heure, en heures au-delà, arrondi
 * vers zéro à la demi-heure (2 h 50 donne « dans 2,5 heures ») pour ne jamais annoncer une échéance plus lointaine.
 */
export function formatRemaining(expiresAt: string, now: Date, locale: Locale): string {
  const minutes = Math.round((Date.parse(expiresAt) - now.getTime()) / 60_000);
  const format = new Intl.RelativeTimeFormat(locale, { numeric: 'always' });
  if (Math.abs(minutes) < 60) {
    return format.format(minutes, 'minute');
  }
  return format.format(Math.trunc(minutes / 30) / 2, 'hour');
}

/** Applique fn à chaque élément, au plus limit appels en même temps, en gardant l'ordre des résultats. */
export async function mapWithLimit<T, R>(items: readonly T[], limit: number, fn: (item: T) => Promise<R>): Promise<R[]> {
  const results: R[] = new Array(items.length);
  let next = 0;

  async function worker(): Promise<void> {
    while (next < items.length) {
      const index = next++;
      results[index] = await fn(items[index]);
    }
  }

  await Promise.all(Array.from({ length: Math.min(limit, items.length) }, worker));
  return results;
}

/** Usage cumulé des buckets d'un même driver. */
export interface DriverUsage {
  driver: string;
  driverType: string;
  buckets: number;
  objects: number;
  size: number;
}

/** Buckets, objets et volume par driver, du plus gros volume au plus petit. */
export function usageByDriver(
  buckets: readonly { driver?: string; driverType?: string; objectCount?: number; totalSize?: number }[],
): DriverUsage[] {
  const usage = new Map<string, DriverUsage>();
  for (const bucket of buckets) {
    const driver = bucket.driver ?? '—';
    const current = usage.get(driver) ?? { driver, driverType: bucket.driverType ?? '—', buckets: 0, objects: 0, size: 0 };
    current.buckets++;
    current.objects += bucket.objectCount ?? 0;
    current.size += bucket.totalSize ?? 0;
    usage.set(driver, current);
  }
  return [...usage.values()].sort((a, b) => b.size - a.size);
}
