import { describe, expect, it } from 'vitest';
import { allows } from './rights';

describe('allows', () => {
  it('grants a right that is held', () => {
    expect(allows(['WRITE'], 'WRITE')).toBe(true);
  });

  it('grants the rights implied by a higher one, as the API does', () => {
    expect(allows(['ADMIN'], 'READ')).toBe(true);
    expect(allows(['ADMIN'], 'WRITE')).toBe(true);
    expect(allows(['WRITE'], 'READ')).toBe(true);
  });

  it('refuses a higher right, and everything without rights', () => {
    expect(allows(['READ'], 'WRITE')).toBe(false);
    expect(allows(['WRITE'], 'ADMIN')).toBe(false);
    expect(allows([], 'READ')).toBe(false);
  });
});
