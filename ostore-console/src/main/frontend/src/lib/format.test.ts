import { describe, expect, it } from 'vitest';
import { formatSize, shortId } from './format';

describe('formatSize', () => {
  it('shows bytes below one kibibyte', () => {
    expect(formatSize(512, 'en')).toBe('512 B');
  });

  it('uses binary units with one decimal', () => {
    expect(formatSize(1536, 'en')).toBe('1.5 KiB');
    expect(formatSize(5 * 1024 ** 3, 'en')).toBe('5 GiB');
  });

  it('uses French units and decimal separator', () => {
    expect(formatSize(1536, 'fr')).toBe('1,5 Kio');
    expect(formatSize(0, 'fr')).toBe('0 o');
  });

  it('stops at the largest unit', () => {
    expect(formatSize(2 * 1024 ** 5, 'en')).toBe('2,048 TiB');
  });
});

describe('shortId', () => {
  it('keeps the last eight characters: random in a UUID v7, unlike the leading timestamp', () => {
    expect(shortId('01a23606-b76c-72f0-a9b5-f1f38ce173c6')).toBe('8ce173c6');
    expect(shortId('01a23606-b77d-7aaa-8f00-0123456789ab')).toBe('456789ab');
  });

  it('shows a dash when there is no identifier', () => {
    expect(shortId(undefined)).toBe('—');
  });
});
