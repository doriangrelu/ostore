import { LOCALES, type Locale, MESSAGES, type Messages } from './messages';

/** Clé du choix de langue dans le stockage du navigateur (simple confort, absent en navigation privée). */
const STORAGE_KEY = 'ostore.console.locale';

function isLocale(value: string | null | undefined): value is Locale {
  return LOCALES.includes(value as Locale);
}

function storedLocale(): Locale | undefined {
  try {
    const value = localStorage.getItem(STORAGE_KEY);
    return isLocale(value) ? value : undefined;
  } catch {
    // Stockage indisponible (navigation privée, données bloquées) : langue du navigateur.
    return undefined;
  }
}

/** Langue choisie, sinon celle du navigateur si elle est traduite, sinon l'anglais. */
function initialLocale(): Locale {
  const browser = navigator.language.slice(0, 2);
  return storedLocale() ?? (isLocale(browser) ? browser : 'en');
}

/** Langue courante de l'interface et ses libellés, réactifs. */
class I18n {
  locale = $state<Locale>(initialLocale());

  get t(): Messages {
    return MESSAGES[this.locale];
  }

  set(locale: Locale): void {
    this.locale = locale;
    try {
      localStorage.setItem(STORAGE_KEY, locale);
    } catch {
      // Stockage indisponible : le choix vaut pour la session seulement.
    }
  }
}

export const i18n = new I18n();

/** Statut d'un objet dans la langue de l'interface ; un statut inconnu de la console s'affiche tel quel. */
export function statusLabel(status: string | undefined): string {
  const labels: Record<string, string> = i18n.t.objects.statuses;
  return status ? (labels[status] ?? status) : '—';
}

/** Statut d'une transaction dans la langue de l'interface ; un statut inconnu de la console s'affiche tel quel. */
export function transactionStatusLabel(status: string | undefined): string {
  const labels: Record<string, string> = i18n.t.transactions.statuses;
  return status ? (labels[status] ?? status) : '—';
}
