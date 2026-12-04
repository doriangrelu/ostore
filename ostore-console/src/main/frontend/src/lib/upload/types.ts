import type { ObjectDetails, Problem } from '$lib/api/client';

/** Où va le contenu : un nouvel objet dans un bucket, ou le remplacement du contenu d'un objet. */
export type UploadTarget = { bucket: string } | { objectId: string };

/** Nom, type et métadonnées de l'objet, communiqués au démarrage de l'envoi. */
export interface UploadRequest {
  name?: string;
  contentType?: string;
  metadata?: Record<string, string>;
}

export interface UploadInfo {
  uploadId: string;
  objectId: string;
  minPartSize: number;
  status: 'OPEN' | 'COMPLETED' | 'ABORTED';
  parts: ReceivedPart[];
}

export interface ReceivedPart {
  partNumber: number;
  size: number;
  etag: string;
}

/** Appels du serveur dont l'envoi en parties a besoin ; chacun lève une erreur si l'appel échoue. */
export interface PartsApi {
  start(target: UploadTarget, request: UploadRequest): Promise<UploadInfo>;
  putPart(uploadId: string, partNumber: number, content: Blob, signal?: AbortSignal): Promise<ReceivedPart>;
  get(uploadId: string): Promise<UploadInfo>;
  complete(uploadId: string, parts: { partNumber: number; etag: string }[]): Promise<ObjectDetails>;
  abort(uploadId: string): Promise<void>;
  getObject(objectId: string): Promise<ObjectDetails>;
}

export interface MultipartOptions {
  api: PartsApi;
  request?: UploadRequest;
  partSize?: number;
  concurrency?: number;
  /** Nouvelles tentatives par partie, après le premier essai. */
  retries?: number;
  retryDelayMs?: number;
  /** Octets acquittés par le serveur, sur le total du fichier. */
  onProgress?: (sent: number, total: number) => void;
  /** Toutes les parties sont parties, la finalisation commence : elle ne s'annule plus. */
  onCompleting?: () => void;
  signal?: AbortSignal;
}

/** Le serveur a refusé un appel (réponse d'erreur) : inutile de le rejouer tel quel. */
export class ApiProblemError extends Error {
  constructor(
    readonly status: number,
    readonly problem?: Problem,
  ) {
    super(problem?.code ?? `HTTP ${status}`);
  }
}

/** L'envoi en parties est désactivé sur ce serveur (501) : la console revient à l'envoi simple. */
export class MultipartDisabledError extends Error {
  constructor() {
    super('MULTIPART_DISABLED');
  }
}

/** Des parties n'ont pas pu partir : l'envoi reste ouvert côté serveur et peut être repris. */
export class ResumableUploadError extends Error {
  constructor(
    readonly uploadId: string,
    readonly reason: unknown,
  ) {
    super('Upload interrupted');
  }
}

/** L'utilisateur a annulé l'envoi ; il a été abandonné côté serveur. */
export class UploadCancelledError extends Error {
  constructor() {
    super('Upload cancelled');
  }
}

/** Résultat d'un envoi, de la même forme que celui du client de l'API : data ou error. */
export interface UploadResult {
  data?: ObjectDetails;
  error?: Problem;
  response?: Response;
}

export interface Part {
  number: number;
  start: number;
  end: number;
}
