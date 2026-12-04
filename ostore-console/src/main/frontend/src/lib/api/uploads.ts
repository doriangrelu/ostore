import {
  ApiProblemError,
  MultipartDisabledError,
  type PartsApi,
  type ReceivedPart,
  type UploadInfo,
  type UploadRequest,
  type UploadTarget,
} from '$lib/upload/multipart';
import { api, type UploadDetails } from './client';

/** Réponse d'erreur du client de l'API → erreur typée ; 501 : l'envoi en parties est désactivé. */
function failure(error: unknown, response: Response): Error {
  if (response.status === 501) {
    return new MultipartDisabledError();
  }
  return new ApiProblemError(response.status, error as ApiProblemError['problem']);
}

/** Appels de l'envoi en parties (guide « Envoi en plusieurs parties »), sans transaction : objet actif à la fin. */
export const partsApi: PartsApi = {
  async start(target: UploadTarget, request: UploadRequest): Promise<UploadInfo> {
    const result =
      'bucket' in target
        ? await api.POST('/api/v1/buckets/{bucket}/uploads', { params: { path: { bucket: target.bucket } }, body: request })
        : await api.POST('/api/v1/objects/{id}/uploads', { params: { path: { id: target.objectId } }, body: request });
    if (result.error !== undefined) {
      throw failure(result.error, result.response);
    }
    return toInfo(result.data);
  },

  async putPart(uploadId, partNumber, content, signal): Promise<ReceivedPart> {
    const result = await api.PUT('/api/v1/uploads/{uploadId}/parts/{partNumber}', {
      params: {
        path: { uploadId, partNumber },
        // Fixé par le navigateur d'après la partie ; déclaré pour le typage du contrat.
        header: { 'Content-Length': content.size },
      },
      body: content as unknown as string,
      bodySerializer: (part: unknown) => part as BodyInit,
      signal,
    });
    if (result.error !== undefined) {
      throw failure(result.error, result.response);
    }
    return { partNumber: result.data.partNumber ?? partNumber, size: result.data.size ?? content.size, etag: result.data.etag ?? '' };
  },

  async get(uploadId): Promise<UploadInfo> {
    const result = await api.GET('/api/v1/uploads/{uploadId}', { params: { path: { uploadId } } });
    if (result.error !== undefined) {
      throw failure(result.error, result.response);
    }
    return toInfo(result.data);
  },

  async complete(uploadId, parts) {
    const result = await api.POST('/api/v1/uploads/{uploadId}/complete', {
      params: { path: { uploadId } },
      body: { parts },
    });
    if (result.error !== undefined) {
      throw failure(result.error, result.response);
    }
    return result.data;
  },

  async abort(uploadId): Promise<void> {
    const result = await api.DELETE('/api/v1/uploads/{uploadId}', { params: { path: { uploadId } } });
    if (result.error !== undefined) {
      throw failure(result.error, result.response);
    }
  },

  async getObject(objectId) {
    const result = await api.GET('/api/v1/objects/{id}', { params: { path: { id: objectId } } });
    if (result.error !== undefined) {
      throw failure(result.error, result.response);
    }
    return result.data;
  },
};

function toInfo(body: UploadDetails): UploadInfo {
  return {
    uploadId: body.uploadId ?? '',
    objectId: body.objectId ?? '',
    minPartSize: body.minPartSize ?? 0,
    status: body.status ?? 'OPEN',
    parts: (body.parts ?? []).map((part) => ({
      partNumber: part.partNumber ?? 0,
      size: part.size ?? 0,
      etag: part.etag ?? '',
    })),
  };
}
