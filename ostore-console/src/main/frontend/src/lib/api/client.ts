import createClient from 'openapi-fetch';
// schema.d.ts est généré (npm run generate, lancé aussi par dev, check et build) et n'est pas versionné.
import type { paths } from './schema';

/**
 * Client de l'API publique d'OStore, seule API qu'appelle la console (ADR-0017) : même origine, types générés
 * depuis la spécification versionnée dans openapi/ostore.json.
 */
export const api = createClient<paths>({ baseUrl: '' });
