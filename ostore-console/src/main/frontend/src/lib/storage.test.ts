import { describe, expect, it } from 'vitest';
import { isValidLocation } from './storage';

describe('isValidLocation', () => {
  it('accepts the root and relative lowercase segments', () => {
    for (const location of ['', 'tenants', 'tenants/acme', 'a.b/c_d-e/2026']) {
      expect(isValidLocation(location), location).toBe(true);
    }
  });

  it('rejects what the server refuses', () => {
    for (const location of ['../escape', '/absolute', 'a/../b', 'a//b', 'UPPER', 'with space', 'a/./b', 'trailing/', 'x'.repeat(256)]) {
      expect(isValidLocation(location), location).toBe(false);
    }
  });
});
