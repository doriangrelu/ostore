import { describe, expect, it } from 'vitest';
import {
  ApiProblemError,
  MULTIPART_THRESHOLD,
  MultipartDisabledError,
  ResumableUploadError,
  UploadCancelledError,
  resume,
  sendContent,
  splitParts,
  uploadInParts,
  type PartsApi,
  type UploadInfo,
} from './multipart';

const MIB = 1024 * 1024;

/** Fichier de taille donnée, sans allouer son contenu : seuls size et slice() servent. */
function fileOf(size: number): File {
  return { size, name: 'big.bin', type: 'video/mp4', slice: (start: number, end: number) => ({ size: end - start }) } as unknown as File;
}

/** API de parties en mémoire : mesure la concurrence, peut échouer sur commande. */
class FakeApi implements PartsApi {
  sent: number[] = [];
  aborted: string[] = [];
  completed: { partNumber: number; etag: string }[] | undefined;
  received: { partNumber: number; size: number; etag: string }[] = [];
  inFlight = 0;
  maxInFlight = 0;
  failures = new Map<number, number>();
  startError: Error | undefined;
  status: UploadInfo['status'] = 'OPEN';

  async start(): Promise<UploadInfo> {
    if (this.startError) {
      throw this.startError;
    }
    return this.info();
  }

  async putPart(_uploadId: string, partNumber: number, blob: Blob) {
    this.inFlight++;
    this.maxInFlight = Math.max(this.maxInFlight, this.inFlight);
    await new Promise((done) => setTimeout(done, 1));
    this.inFlight--;

    const remaining = this.failures.get(partNumber) ?? 0;
    if (remaining > 0) {
      this.failures.set(partNumber, remaining - 1);
      throw new Error('network down');
    }

    this.sent.push(partNumber);
    return { partNumber, size: blob.size, etag: `etag-${partNumber}` };
  }

  async get(): Promise<UploadInfo> {
    return this.info();
  }

  async complete(_uploadId: string, parts: { partNumber: number; etag: string }[]) {
    this.completed = parts;
    return { id: 'object-1' };
  }

  async abort(uploadId: string) {
    this.aborted.push(uploadId);
  }

  async getObject() {
    return { id: 'object-1' };
  }

  private info(): UploadInfo {
    return { uploadId: 'upload-1', objectId: 'object-1', minPartSize: 5 * MIB, status: this.status, parts: this.received };
  }
}

const quick = { retryDelayMs: 0 };
describe('splitParts', () => {
  it('cuts 40 MiB into 16, 16 and 8 MiB numbered from 1', () => {
    const parts = splitParts(40 * MIB, 16 * MIB);

    expect(parts.map((part) => part.number)).toEqual([1, 2, 3]);
    expect(parts.map((part) => part.end - part.start)).toEqual([16 * MIB, 16 * MIB, 8 * MIB]);
    expect(parts[2].end).toBe(40 * MIB);
  });
});

describe('uploadInParts', () => {
  it('sends every part and completes with the ETags in order', async () => {
    const api = new FakeApi();

    const object = await uploadInParts(fileOf(40 * MIB), { bucket: 'demo' }, { api, ...quick });

    expect(object.id).toBe('object-1');
    expect(api.completed).toEqual([
      { partNumber: 1, etag: 'etag-1' },
      { partNumber: 2, etag: 'etag-2' },
      { partNumber: 3, etag: 'etag-3' },
    ]);
  });

  it('never has more parts in flight than the concurrency', async () => {
    const api = new FakeApi();

    await uploadInParts(fileOf(160 * MIB), { bucket: 'demo' }, { api, concurrency: 4, ...quick });

    expect(api.sent).toHaveLength(10);
    expect(api.maxInFlight).toBe(4);
  });

  it('retries a part that fails twice', async () => {
    const api = new FakeApi();
    api.failures.set(2, 2);

    await uploadInParts(fileOf(40 * MIB), { bucket: 'demo' }, { api, ...quick });

    expect(api.completed).toHaveLength(3);
  });

  it('rejects with a resumable error carrying the upload id when a part fails 4 times', async () => {
    const api = new FakeApi();
    api.failures.set(2, 4);

    const failure = await uploadInParts(fileOf(40 * MIB), { bucket: 'demo' }, { api, ...quick }).catch((e) => e);

    expect(failure).toBeInstanceOf(ResumableUploadError);
    expect(failure.uploadId).toBe('upload-1');
    expect(api.completed).toBeUndefined();
    expect(api.aborted).toEqual([]);
  });

  it('does not retry a part the server rejects', async () => {
    const api = new FakeApi();
    let calls = 0;
    api.putPart = async () => {
      calls++;
      throw new ApiProblemError(400, { code: 'PART_TOO_SMALL' });
    };

    const failure = await uploadInParts(fileOf(40 * MIB), { bucket: 'demo' }, { api, concurrency: 1, ...quick }).catch((e) => e);

    expect(failure).toBeInstanceOf(ApiProblemError);
    expect(calls).toBe(1);
    expect(api.aborted).toEqual(['upload-1']);
  });

  it('aborts the upload and keeps the error when completion is rejected', async () => {
    const api = new FakeApi();
    api.complete = async () => {
      throw new ApiProblemError(409, { code: 'UPLOAD_CLOSED' });
    };

    const failure = await uploadInParts(fileOf(40 * MIB), { bucket: 'demo' }, { api, ...quick }).catch((e) => e);

    expect(failure).toBeInstanceOf(ApiProblemError);
    expect(api.aborted).toEqual(['upload-1']);
  });

  it('keeps the original error when the best-effort abort fails', async () => {
    const api = new FakeApi();
    api.putPart = async () => {
      throw new ApiProblemError(413, { code: 'OBJECT_TOO_LARGE' });
    };
    api.abort = async () => {
      throw new Error('network down');
    };

    const failure = await uploadInParts(fileOf(40 * MIB), { bucket: 'demo' }, { api, ...quick }).catch((e) => e);

    expect(failure).toBeInstanceOf(ApiProblemError);
    expect(failure.status).toBe(413);
  });

  it('still reports the cancellation when the abort call fails', async () => {
    const api = new FakeApi();
    api.abort = async () => {
      throw new Error('network down');
    };
    const controller = new AbortController();
    controller.abort();

    const failure = await uploadInParts(fileOf(40 * MIB), { bucket: 'demo' }, { api, ...quick, signal: controller.signal }).catch((e) => e);

    expect(failure).toBeInstanceOf(UploadCancelledError);
  });

  it('reaches 100 % progress', async () => {
    const api = new FakeApi();
    const seen: number[] = [];

    await uploadInParts(fileOf(40 * MIB), { bucket: 'demo' }, { api, ...quick, onProgress: (sent, total) => seen.push(sent / total) });

    expect(seen.at(-1)).toBe(1);
    expect(seen).toEqual([...seen].sort((a, b) => a - b));
  });

  it('announces the completion once every part is sent, just before completing', async () => {
    const api = new FakeApi();
    const events: string[] = [];
    const complete = api.complete.bind(api);
    api.complete = async (uploadId, parts) => {
      events.push('complete');
      return complete(uploadId, parts);
    };

    await uploadInParts(fileOf(40 * MIB), { bucket: 'demo' }, { api, ...quick, onCompleting: () => events.push(`completing after ${api.sent.length} parts`) });

    expect(events).toEqual(['completing after 3 parts', 'complete']);
  });

  it('aborts the upload when cancelled', async () => {
    const api = new FakeApi();
    const controller = new AbortController();
    controller.abort();

    const failure = await uploadInParts(fileOf(40 * MIB), { bucket: 'demo' }, { api, ...quick, signal: controller.signal }).catch((e) => e);

    expect(failure).toBeInstanceOf(UploadCancelledError);
    expect(api.aborted).toEqual(['upload-1']);
  });
});

describe('resume', () => {
  it('sends only the missing parts', async () => {
    const api = new FakeApi();
    api.received = [
      { partNumber: 1, size: 16 * MIB, etag: 'old-1' },
      { partNumber: 3, size: 8 * MIB, etag: 'old-3' },
    ];

    await resume('upload-1', fileOf(40 * MIB), { api, ...quick });

    expect(api.sent).toEqual([2]);
    expect(api.completed).toEqual([
      { partNumber: 1, etag: 'old-1' },
      { partNumber: 2, etag: 'etag-2' },
      { partNumber: 3, etag: 'old-3' },
    ]);
  });

  it('resends a received part whose size differs from the file', async () => {
    const api = new FakeApi();
    api.received = [{ partNumber: 1, size: 5 * MIB, etag: 'stale' }];

    await resume('upload-1', fileOf(40 * MIB), { api, ...quick });

    expect(api.sent).toContain(1);
  });

  it('returns the object when the upload was already completed', async () => {
    const api = new FakeApi();
    api.status = 'COMPLETED';

    const object = await resume('upload-1', fileOf(40 * MIB), { api, ...quick });

    expect(object.id).toBe('object-1');
    expect(api.sent).toEqual([]);
  });
});

describe('sendContent', () => {
  const simple = async () => ({ data: { id: 'simple' } });

  it('uses the simple upload below the threshold', async () => {
    const api = new FakeApi();

    const result = await sendContent(fileOf(MULTIPART_THRESHOLD - 1), { bucket: 'demo' }, simple, { api, ...quick });

    expect(result.data?.id).toBe('simple');
    expect(api.completed).toBeUndefined();
  });

  it('uses parts from the threshold', async () => {
    const api = new FakeApi();

    const result = await sendContent(fileOf(MULTIPART_THRESHOLD), { bucket: 'demo' }, simple, { api, ...quick });

    expect(result.data?.id).toBe('object-1');
  });

  it('reports a cancellation when the simple upload is aborted', async () => {
    const controller = new AbortController();
    controller.abort();
    const aborted = async () => {
      throw new DOMException('aborted', 'AbortError');
    };

    const failure = await sendContent(fileOf(MIB), { bucket: 'demo' }, aborted, { api: new FakeApi(), ...quick, signal: controller.signal }).catch((e) => e);

    expect(failure).toBeInstanceOf(UploadCancelledError);
  });

  it('falls back to the simple upload when multipart is disabled', async () => {
    const api = new FakeApi();
    api.startError = new MultipartDisabledError();

    const result = await sendContent(fileOf(MULTIPART_THRESHOLD), { bucket: 'demo' }, simple, { api, ...quick });

    expect(result.data?.id).toBe('simple');
  });

  it('turns a server problem into an error result', async () => {
    const api = new FakeApi();
    api.startError = new ApiProblemError(404, { code: 'OBJECT_NOT_FOUND' });

    const result = await sendContent(fileOf(MULTIPART_THRESHOLD), { objectId: 'x' }, simple, { api, ...quick });

    expect(result.error?.code).toBe('OBJECT_NOT_FOUND');
    expect(result.response?.status).toBe(404);
  });
});
