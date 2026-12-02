import { describe, expect, it } from 'vitest';
import { expiresBefore, isIsoDuration } from './transactions';

describe('expiresBefore', () => {
  it('adds the window to now, as an ISO-8601 instant', () => {
    expect(expiresBefore(new Date('2026-12-02T10:00:00Z'), 15)).toBe('2026-12-02T10:15:00.000Z');
    expect(expiresBefore(new Date('2026-12-02T10:00:00Z'), 24 * 60)).toBe('2026-12-03T10:00:00.000Z');
  });
});

describe('isIsoDuration', () => {
  it('accepts the durations the server reads', () => {
    for (const duration of ['PT15M', 'PT1H', 'PT1H30M', 'P1D', 'P1DT2H', 'PT90S', 'PT0.5S', 'PT0,5S', 'PT1.S', 'pt1h']) {
      expect(isIsoDuration(duration), duration).toBe(true);
    }
  });

  it('rejects anything else, including empty designators', () => {
    for (const duration of ['', '1h', 'P', 'PT', 'P1H', 'PT1D', 'PT1H ', 'P1W', 'P1M', 'PT0.1234567891S', '-PT1H']) {
      expect(isIsoDuration(duration), duration).toBe(false);
    }
  });
});
