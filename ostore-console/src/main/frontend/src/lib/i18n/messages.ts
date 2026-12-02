import { en, type Messages } from './en';
import { fr } from './fr';

/** Langues de l'interface. */
export type Locale = 'en' | 'fr';

export const LOCALES: readonly Locale[] = ['en', 'fr'];

export type { Messages };

/** Dictionnaires par langue : un fichier par langue (en.ts, fr.ts). */
export const MESSAGES: Record<Locale, Messages> = { en, fr };
