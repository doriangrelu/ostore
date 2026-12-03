import createClient, { type Middleware } from 'openapi-fetch';
// schema.d.ts est généré (npm run generate, lancé aussi par dev, check et build) et n'est pas versionné.
import type { components, paths } from './schema';

/**
 * Client de l'API publique d'OStore, seule API qu'appelle la console (ADR-0017) : même origine, types générés
 * depuis la spécification versionnée dans openapi/ostore.json.
 */
export const api = createClient<paths>({ baseUrl: '' });

/** Connexion de la console par code d'autorisation, côté serveur (ADR-0008 §4). */
export const LOGIN_URL = '/oauth2/authorization/ostore-console';

/** Jeton CSRF de la session : cookie posé par OStore, renvoyé en en-tête sur tout appel qui modifie. */
const CSRF_COOKIE = 'XSRF-TOKEN';
export const CSRF_HEADER = 'X-XSRF-TOKEN';
const SAFE_METHODS = ['GET', 'HEAD', 'OPTIONS'];

/** Valeur du jeton CSRF, absente quand la sécurité est coupée. */
export function csrfToken(): string | undefined {
  const cookie = document.cookie.split('; ').find((entry) => entry.startsWith(`${CSRF_COOKIE}=`));
  return cookie === undefined ? undefined : decodeURIComponent(cookie.slice(CSRF_COOKIE.length + 1));
}

/** Joint le jeton CSRF ; sur un 401 (session absente ou expirée), mène à la connexion. */
const session: Middleware = {
  onRequest({ request }) {
    const token = csrfToken();
    if (token !== undefined && !SAFE_METHODS.includes(request.method)) {
      request.headers.set(CSRF_HEADER, token);
    }
    return request;
  },
  onResponse({ response }) {
    if (response.status === 401) {
      window.location.assign(LOGIN_URL);
    }
    return response;
  },
};

api.use(session);

type Schemas = components['schemas'];
export type Bucket = Schemas['BucketResponse'];
export type Driver = Schemas['DriverResponse'];
export type Layout = Schemas['LayoutResponse'];
export type StorageStatus = Schemas['BucketStorageStatusResponse'];
export type StorageMigrationMode = NonNullable<Schemas['UpdateBucketStorageRequest']['migration']>;
export type ObjectDetails = Schemas['ObjectResponse'];
export type ObjectStorage = Schemas['ObjectStorageResponse'];
export type ObjectSummary = Schemas['ObjectSummaryResponse'];
export type Identity = Schemas['IdentityResponse'];
export type Problem = Schemas['ProblemDetail'];
export type Transaction = Schemas['TransactionResponse'];
export type TransactionSummary = Schemas['TransactionSummaryResponse'];
export type TransactionStatus = NonNullable<Transaction['status']>;

/** Adresse du contenu d'un objet : servi en pièce jointe, la console ne l'affiche jamais (ADR-0017 §4). */
export function contentUrl(id: string): string {
  return `/api/v1/objects/${encodeURIComponent(id)}/content`;
}
