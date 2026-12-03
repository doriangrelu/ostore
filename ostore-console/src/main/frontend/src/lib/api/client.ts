import createClient from 'openapi-fetch';
// schema.d.ts est généré (npm run generate, lancé aussi par dev, check et build) et n'est pas versionné.
import type { components, paths } from './schema';

/**
 * Client de l'API publique d'OStore, seule API qu'appelle la console (ADR-0017) : même origine, types générés
 * depuis la spécification versionnée dans openapi/ostore.json.
 */
export const api = createClient<paths>({ baseUrl: '' });

type Schemas = components['schemas'];
export type Bucket = Schemas['BucketResponse'];
export type Driver = Schemas['DriverResponse'];
export type Layout = Schemas['LayoutResponse'];
export type StorageStatus = Schemas['BucketStorageStatusResponse'];
export type StorageMigrationMode = NonNullable<Schemas['UpdateBucketStorageRequest']['migration']>;
export type ObjectDetails = Schemas['ObjectResponse'];
export type ObjectStorage = Schemas['ObjectStorageResponse'];
export type ObjectSummary = Schemas['ObjectSummaryResponse'];
export type Problem = Schemas['ProblemDetail'];
export type Transaction = Schemas['TransactionResponse'];
export type TransactionSummary = Schemas['TransactionSummaryResponse'];
export type TransactionStatus = NonNullable<Transaction['status']>;

/** Adresse du contenu d'un objet : servi en pièce jointe, la console ne l'affiche jamais (ADR-0017 §4). */
export function contentUrl(id: string): string {
  return `/api/v1/objects/${encodeURIComponent(id)}/content`;
}
