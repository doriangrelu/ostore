import type { ObjectDetails } from '$lib/api/client';
import {
  ApiProblemError,
  MultipartDisabledError,
  type MultipartOptions,
  type Part,
  type ReceivedPart,
  ResumableUploadError,
  type UploadInfo,
  UploadCancelledError,
  type UploadResult,
  type UploadTarget,
} from './types';

export * from './types';

/** Taille à partir de laquelle la console envoie un fichier en parties plutôt qu'en un seul flux. */
export const MULTIPART_THRESHOLD = 100 * 1024 * 1024;

const DEFAULT_PART_SIZE = 16 * 1024 * 1024;
const MAX_PARTS = 10_000;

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

/** Abandonne l'envoi côté serveur sans masquer l'erreur en cours : un échec de l'abandon est tracé, pas relancé. */
async function abortQuietly(uploadId: string, options: MultipartOptions): Promise<void> {
  try {
    await options.api.abort(uploadId);
  } catch (error) {
    console.warn('OStore upload abort failed', error);
  }
}

async function cancelled(uploadId: string, options: MultipartOptions): Promise<never> {
  await abortQuietly(uploadId, options);
  throw new UploadCancelledError();
}

/** Erreur à relancer : reprenable si elle est passagère ; sinon le serveur a refusé, l'envoi est abandonné. */
async function failed(uploadId: string, error: unknown, options: MultipartOptions): Promise<never> {
  if (isRetryable(error)) {
    throw new ResumableUploadError(uploadId, error);
  }
  await abortQuietly(uploadId, options);
  throw error;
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
    return failed(uploadId, error, options);
  }

  return complete(uploadId, parts, etags, options);
}

async function complete(
  uploadId: string,
  parts: Part[],
  etags: Map<number, string>,
  options: MultipartOptions,
): Promise<ObjectDetails> {
  options.onCompleting?.();
  try {
    return await options.api.complete(
      uploadId,
      parts.map((part) => ({ partNumber: part.number, etag: etags.get(part.number) as string })),
    );
  } catch (error) {
    return failed(uploadId, error, options);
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

/** Envoi en un seul flux : interrompu par le signal, il se signale comme une annulation. */
async function simpleUnlessCancelled(simple: () => Promise<UploadResult>, options: MultipartOptions): Promise<UploadResult> {
  try {
    return await simple();
  } catch (error) {
    if (options.signal?.aborted) {
      throw new UploadCancelledError();
    }
    throw error;
  }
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
    return simpleUnlessCancelled(simple, options);
  }

  try {
    return { data: await uploadInParts(file, target, options) };
  } catch (error) {
    if (error instanceof MultipartDisabledError) {
      return simpleUnlessCancelled(simple, options);
    }
    return toResult(error);
  }
}
