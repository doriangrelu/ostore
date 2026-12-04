import type { Metadata } from '$lib/metadata';
import { toMetaHeaders } from '$lib/metadata';
import { type UploadResult, type UploadTarget, resumeContent, sendContent } from '$lib/upload/multipart';
import { api } from './client';
import { partsApi } from './uploads';

/** Contenu à envoyer : le fichier part en flux, sans être lu en mémoire par la console. */
export interface ContentUpload {
  file: File;
  name: string;
  metadata: Metadata;
}

/** Suivi d'un envoi en parties : progression, annulation, et reprise d'un envoi interrompu. */
export interface UploadControl {
  /** Octets acquittés par le serveur, sur le total du fichier. */
  onProgress?: (sent: number, total: number) => void;
  /** La finalisation de l'envoi en parties commence : l'envoi ne s'annule plus. */
  onCompleting?: () => void;
  signal?: AbortSignal;
  /** Identifiant de l'envoi à reprendre, tel que le porte ResumableUploadError. */
  resumeId?: string;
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

/**
 * Envoie le contenu en parties à partir du seuil (ou reprend l'envoi interrompu), en un seul flux en dessous ou quand
 * le serveur désactive les parties. Sans en-tête de transaction : l'objet est actif à la fin.
 */
function send(
  upload: ContentUpload,
  target: UploadTarget,
  simple: () => Promise<UploadResult>,
  control: UploadControl = {},
): Promise<UploadResult> {
  const options = {
    api: partsApi,
    request: {
      name: upload.name.trim() || undefined,
      contentType: upload.file.type || undefined,
      metadata: upload.metadata,
    },
    onProgress: control.onProgress,
    onCompleting: control.onCompleting,
    signal: control.signal,
  };

  if (control.resumeId !== undefined) {
    return resumeContent(control.resumeId, upload.file, options);
  }
  return sendContent(upload.file, target, simple, options);
}

/** Dépose un nouvel objet dans un bucket. */
export function uploadObject(bucket: string, upload: ContentUpload, control?: UploadControl): Promise<UploadResult> {
  const { header, query, body, bodySerializer } = contentRequest(upload);
  const simple = () =>
    api.POST('/api/v1/buckets/{bucket}/objects', { params: { path: { bucket }, query, header }, body, bodySerializer, signal: control?.signal });
  return send(upload, { bucket }, simple, control);
}

/** Remplace le contenu d'un objet existant. */
export function replaceObject(id: string, upload: ContentUpload, control?: UploadControl): Promise<UploadResult> {
  const { header, query, body, bodySerializer } = contentRequest(upload);
  const simple = () =>
    api.PUT('/api/v1/objects/{id}/content', { params: { path: { id }, query, header }, body, bodySerializer, signal: control?.signal });
  return send(upload, { objectId: id }, simple, control);
}
