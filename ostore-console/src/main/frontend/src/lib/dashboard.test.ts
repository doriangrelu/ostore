import { describe, expect, it } from 'vitest';
import { countLabel, formatRemaining, mapWithLimit, soonest, usageByDriver } from './dashboard';

describe('countLabel', () => {
  it('shows the exact count of a last page', () => {
    expect(countLabel(42, false, 'en')).toBe('42');
  });

  it('marks a count that stops at a full page', () => {
    expect(countLabel(1000, true, 'en')).toBe('1,000+');
    expect(countLabel(1000, true, 'fr')).toBe('1 000+');
  });
});

describe('soonest', () => {
  const at = (expiresAt: string) => ({ id: expiresAt, expiresAt });

  it('keeps the transactions that expire first, nearest first', () => {
    const list = [at('2026-12-02T12:00:00Z'), at('2026-12-02T10:00:00Z'), at('2026-12-02T11:00:00Z')];
    expect(soonest(list, 2).map((t) => t.expiresAt)).toEqual(['2026-12-02T10:00:00Z', '2026-12-02T11:00:00Z']);
  });

  it('puts a transaction without deadline last and does not change the input', () => {
    const list: { id: string; expiresAt?: string }[] = [{ id: 'none' }, at('2026-12-02T10:00:00Z')];
    expect(soonest(list, 5).map((t) => t.id)).toEqual(['2026-12-02T10:00:00Z', 'none']);
    expect(list[0].id).toBe('none');
  });
});

describe('formatRemaining', () => {
  const now = new Date('2026-12-02T10:00:00Z');

  it('says in how many minutes or hours a deadline falls', () => {
    expect(formatRemaining('2026-12-02T10:12:00Z', now, 'en')).toBe('in 12 minutes');
    expect(formatRemaining('2026-12-02T12:30:00Z', now, 'fr')).toBe('dans 2,5 heures');
  });

  it('never announces a deadline later than it is: hours rounded down to the half', () => {
    expect(formatRemaining('2026-12-02T11:30:00Z', now, 'en')).toBe('in 1.5 hours');
    expect(formatRemaining('2026-12-02T12:05:00Z', now, 'en')).toBe('in 2 hours');
  });

  it('says how long ago a passed deadline fell', () => {
    expect(formatRemaining('2026-12-02T09:55:00Z', now, 'en')).toBe('5 minutes ago');
  });
});

describe('mapWithLimit', () => {
  it('keeps the input order and never runs more calls than the limit at once', async () => {
    let running = 0;
    let peak = 0;
    const results = await mapWithLimit([30, 10, 20, 5, 15], 2, async (delay) => {
      running++;
      peak = Math.max(peak, running);
      await new Promise((done) => setTimeout(done, delay));
      running--;
      return delay * 2;
    });

    expect(results).toEqual([60, 20, 40, 10, 30]);
    expect(peak).toBe(2);
  });
});

describe('usageByDriver', () => {
  it('adds up buckets, objects and volume per driver, largest volume first', () => {
    const buckets = [
      { driver: 'local', driverType: 'filesystem', objectCount: 2, totalSize: 100 },
      { driver: 's3-archives', driverType: 's3', objectCount: 5, totalSize: 900 },
      { driver: 'local', driverType: 'filesystem', objectCount: 1, totalSize: 50 },
    ];
    expect(usageByDriver(buckets)).toEqual([
      { driver: 's3-archives', driverType: 's3', buckets: 1, objects: 5, size: 900 },
      { driver: 'local', driverType: 'filesystem', buckets: 2, objects: 3, size: 150 },
    ]);
  });
});
