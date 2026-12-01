import { describe, expect, it } from 'vitest';
import { formatMetadata, parseMetadata, toMetaHeaders } from './metadata';

describe('parseMetadata', () => {
  it('reads one name=value pair per line, ignoring blank lines and spaces around', () => {
    expect(parseMetadata(' author = alice \n\nyear=2026\n')).toEqual({
      ok: true,
      metadata: { author: 'alice', year: '2026' },
    });
  });

  it('keeps an equals sign inside the value', () => {
    expect(parseMetadata('query=a=b')).toEqual({ ok: true, metadata: { query: 'a=b' } });
  });

  it('rejects a line without name, value or equals sign, with its number', () => {
    expect(parseMetadata('a=1\nbroken')).toEqual({ ok: false, line: 2 });
    expect(parseMetadata('=1')).toEqual({ ok: false, line: 1 });
    expect(parseMetadata('a=')).toEqual({ ok: false, line: 1 });
  });

  it('rejects a name the server would refuse, before it breaks the header', () => {
    expect(parseMetadata('Author=alice')).toEqual({ ok: false, line: 1 });
    expect(parseMetadata('a,b=1')).toEqual({ ok: false, line: 1 });
    expect(parseMetadata('auteur€=1')).toEqual({ ok: false, line: 1 });
    expect(parseMetadata(`${'a'.repeat(65)}=1`)).toEqual({ ok: false, line: 1 });
    expect(parseMetadata(`${'a'.repeat(64)}=1`).ok).toBe(true);
  });

  it('rejects a duplicated name', () => {
    expect(parseMetadata('a=1\na=2')).toEqual({ ok: false, line: 2 });
  });
});

describe('formatMetadata', () => {
  it('writes the pairs back, one per line', () => {
    expect(formatMetadata({ author: 'alice', year: '2026' })).toBe('author=alice\nyear=2026');
  });
});

describe('toMetaHeaders', () => {
  it('percent-encodes the values, including commas that would split the header', () => {
    expect(toMetaHeaders({ title: 'a, b é' })).toEqual(['title=a%2C%20b%20%C3%A9']);
  });
});
