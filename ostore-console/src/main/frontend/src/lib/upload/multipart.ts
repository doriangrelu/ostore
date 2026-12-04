import type { ObjectDetails, Problem } from '$lib/api/client';

/** Taille à partir de laquelle la console envoie un fichier en parties plutôt qu'en un seul flux. */
export const MULTIPART_THRESHOLD = 100 * 1024 * 1024;

const DEFAULT_PART_SIZE = 16 * 1024 * 1024;
const MAX_PARTS = 10_000;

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

/** Découpe `size` octets en parties de `partSize` (la dernière peut être plus courte), numérotées à partir de 1. */
export function splitParts(size: number, partSize: number): Part[] {
  const parts: Part[] = [];
  for (let start = 0; start < size; start += partSize) {
    parts.push({ number: parts.length + 1, start, end: Math.min(start + partSize, size) });
  }
  return parts;
}

/** Taille de partie retenue : celle demandée, relevée au minimum du serveur et pour tenir en 10 000 parties. */
function effectivePartSize(requested: number, minPartSize: number, fileSize: number): number {
  return Math.max(requested, minPartSize, Math.ceil(fileSize / MAX_PARTS));
}

const pause = (ms: number) => new Promise((done) => setTimeout(done, ms));

/** Une erreur du serveur autre que 408 et 429 (ou 5xx) ne se règle pas en réessayant. */
function isRetryable(error: unknown): boolean {
  if (!(error instanceof ApiProblemError)) {
    return true;
  }
  return error.status >= 500 || error.status === 408 || error.status === 429;
}

/** Envoie une partie, avec de nouvelles tentatives sur les échecs passagers. */
async function sendPart(uploadId: string, file: File, part: Part, options: MultipartOptions): Promise<ReceivedPart> {
  const retries = options.retries ?? 3;
  for (let attempt = 0; ; attempt++) {
    try {
      return await options.api.putPart(uploadId, part.number, file.slice(part.start, part.end), options.signal);
    } catch (error) {
      if (options.signal?.aborted || attempt >= retries || !isRetryable(error)) {
        throw error;
      }
      await pause((options.retryDelayMs ?? 500) * (attempt + 1));
    }
  }
}

/** Envoie les parties à faire, `concurrency` à la fois ; au premier échec définitif, plus aucune n'est lancée. */
async function sendParts(
  uploadId: string,
  file: File,
  todo: Part[],
  options: MultipartOptions,
  onSent: (part: Part, received: ReceivedPart) => void,
): Promise<void> {
  const queue = [...todo];
  let failure: unknown;

  async function worker(): Promise<void> {
    const stopped = () => failure !== undefined || options.signal?.aborted;
    for (let part = queue.shift(); part && !stopped(); part = queue.shift()) {
      try {
        onSent(part, await sendPart(uploadId, file, part, options));
      } catch (error) {
        failure ??= error;
      }
    }
  }

  const workers = Array.from({ length: Math.max(1, options.concurrency ?? 4) }, worker);
  await Promise.all(workers);
  if (failure !== undefined) {
    throw failure;
  }
}

/** Parties déjà reçues dont la taille est celle de la tranche du fichier : seules celles-là sont conservées. */
function reusableParts(upload: UploadInfo, parts: Part[]): Map<number, string> {
  const etags = new Map<number, string>();
  for (const received of upload.parts) {
    const part = parts[received.partNumber - 1];
    if (part && part.end - part.start === received.size) {
      etags.set(received.partNumber, received.etag);
    }
  }
  return etags;
}

async function cancelled(uploadId: string, options: MultipartOptions): Promise<never> {
  await options.api.abort(uploadId);
  throw new UploadCancelledError();
}

/** Envoie les parties qui manquent à un envoi ouvert, puis le finalise. */
async function transfer(upload: UploadInfo, file: File, options: MultipartOptions): Promise<ObjectDetails> {
  const { uploadId } = upload;
  const size = effectivePartSize(options.partSize ?? DEFAULT_PART_SIZE, upload.minPartSize, file.size);
  const parts = splitParts(file.size, size);
  const etags = reusableParts(upload, parts);
  let sent = parts.filter((part) => etags.has(part.number)).reduce((sum, part) => sum + part.end - part.start, 0);
  options.onProgress?.(sent, file.size);

  try {
    await sendParts(
      uploadId,
      file,
      parts.filter((part) => !etags.has(part.number)),
      options,
      (part, received) => {
        etags.set(part.number, received.etag);
        sent += part.end - part.start;
        options.onProgress?.(sent, file.size);
      },
    );
    options.signal?.throwIfAborted();
  } catch (error) {
    if (options.signal?.aborted) {
      return cancelled(uploadId, options);
    }
    throw isRetryable(error) ? new ResumableUploadError(uploadId, error) : error;
  }

  return complete(uploadId, parts, etags, options);
}

async function complete(
  uploadId: string,
  parts: Part[],
  etags: Map<number, string>,
  options: MultipartOptions,
): Promise<ObjectDetails> {
  try {
    return await options.api.complete(
      uploadId,
      parts.map((part) => ({ partNumber: part.number, etag: etags.get(part.number) as string })),
    );
  } catch (error) {
    throw isRetryable(error) ? new ResumableUploadError(uploadId, error) : error;
  }
}

/** Démarre un envoi en parties et le mène à son terme : l'objet créé ou remplacé est actif à la fin. */
export async function uploadInParts(file: File, target: UploadTarget, options: MultipartOptions): Promise<ObjectDetails> {
  const upload = await options.api.start(target, options.request ?? {});
  return transfer(upload, file, options);
}

/** Reprend un envoi interrompu avec le même fichier : seules les parties absentes du serveur sont renvoyées. */
export async function resume(uploadId: string, file: File, options: MultipartOptions): Promise<ObjectDetails> {
  const upload = await options.api.get(uploadId);

  if (upload.status === 'COMPLETED') {
    return options.api.getObject(upload.objectId);
  }
  if (upload.status !== 'OPEN') {
    throw new ApiProblemError(409, { code: 'UPLOAD_CLOSED' });
  }
  return transfer(upload, file, options);
}

/** Reprend un envoi interrompu ; le résultat est de la même forme que celui de sendContent. */
export async function resumeContent(uploadId: string, file: File, options: MultipartOptions): Promise<UploadResult> {
  try {
    return { data: await resume(uploadId, file, options) };
  } catch (error) {
    return toResult(error);
  }
}

/** Traduit une erreur du serveur en résultat, comme le fait le client de l'API ; relance toute autre erreur. */
export function toResult(error: unknown): UploadResult {
  if (error instanceof ApiProblemError) {
    return { error: error.problem, response: new Response(null, { status: error.status }) };
  }
  throw error;
}

/**
 * Envoie le contenu : en parties à partir du seuil, en un seul flux (`simple`) en dessous, ou quand le serveur
 * désactive l'envoi en parties.
 */
export async function sendContent(
  file: File,
  target: UploadTarget,
  simple: () => Promise<UploadResult>,
  options: MultipartOptions,
): Promise<UploadResult> {
  if (file.size < MULTIPART_THRESHOLD) {
    return simple();
  }

  try {
    return { data: await uploadInParts(file, target, options) };
  } catch (error) {
    if (error instanceof MultipartDisabledError) {
      return simple();
    }
    return toResult(error);
  }
}
