import { toast } from 'svelte-sonner';
import { i18n } from '$lib/i18n/i18n.svelte';
import { ResumableUploadError, UploadCancelledError } from '$lib/upload/multipart';
import type { Problem } from './client';

/**
 * Signale l'échec d'un appel : le code d'erreur OStore en titre et l'explication du serveur, sinon le statut HTTP.
 * Un appel qui n'a pas atteint le serveur n'a pas de réponse.
 */
export function notifyProblem(problem: Problem | undefined, response?: Response): void {
  if (!response) {
    toast.error(i18n.t.errors.title, { description: i18n.t.errors.network });
    return;
  }

  const title = problem?.code ?? `HTTP ${response.status}`;
  toast.error(title, { description: problem?.detail ?? i18n.t.errors.title });
}

/**
 * Lance un appel et signale son échec réseau (serveur injoignable) ; renvoie undefined dans ce cas. Un envoi en parties
 * interrompu ou annulé est relancé tel quel : c'est à la fenêtre d'envoi de le présenter (reprise, annulation).
 */
export async function attempt<T>(call: () => Promise<T>): Promise<T | undefined> {
  try {
    return await call();
  } catch (error) {
    if (error instanceof ResumableUploadError || error instanceof UploadCancelledError) {
      throw error;
    }
    console.warn('OStore API unreachable', error);
    notifyProblem(undefined);
    return undefined;
  }
}
