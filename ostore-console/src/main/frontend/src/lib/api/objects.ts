import type { Metadata } from '$lib/metadata';
import { toMetaHeaders } from '$lib/metadata';
import { api } from './client';

/** Contenu à envoyer : le fichier part en flux, sans être lu en mémoire par la console. */
export interface ContentUpload {
  file: File;
  name: string;
  metadata: Metadata;
}

/** En-têtes et corps communs au dépôt et au remplacement d'un contenu. */
function contentRequest(upload: ContentUpload) {
  return {
    header: {
      // Fixé par le navigateur d'après le fichier ; déclaré pour le typage du contrat.
      'Content-Length': upload.file.size,
      'Content-Type': upload.file.type || 'application/octet-stream',
      'X-OStore-Meta': toMetaHeaders(upload.metadata),
    },
    query: { name: upload.name.trim() || undefined },
    // Le fichier est le corps tel quel : pas de sérialisation JSON.
    body: upload.file as unknown as string,
    bodySerializer: (file: unknown) => file as BodyInit,
  };
}

/** Dépose un nouvel objet dans un bucket. */
export function uploadObject(bucket: string, upload: ContentUpload) {
  const { header, query, body, bodySerializer } = contentRequest(upload);
  return api.POST('/api/v1/buckets/{bucket}/objects', {
    params: { path: { bucket }, query, header },
    body,
    bodySerializer,
  });
}

/** Remplace le contenu d'un objet existant. */
export function replaceObject(id: string, upload: ContentUpload) {
  const { header, query, body, bodySerializer } = contentRequest(upload);
  return api.PUT('/api/v1/objects/{id}/content', {
    params: { path: { id }, query, header },
    body,
    bodySerializer,
  });
}
