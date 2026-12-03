import { describe, expect, it } from 'vitest';
import { LOGIN_RETRY_DELAY_MS, mayStartLogin } from './login';

describe('mayStartLogin', () => {
  const now = 1_000_000;

  it('starts a sign-in when none was started', () => {
    expect(mayStartLogin(undefined, now)).toBe(true);
  });

  it('refuses a new sign-in right after the previous one: the session was not kept', () => {
    expect(mayStartLogin(now - 1, now)).toBe(false);
    expect(mayStartLogin(now - LOGIN_RETRY_DELAY_MS + 1, now)).toBe(false);
  });

  it('starts again once the delay has passed, or when the clock went back', () => {
    expect(mayStartLogin(now - LOGIN_RETRY_DELAY_MS, now)).toBe(true);
    expect(mayStartLogin(now + 5_000, now)).toBe(true);
  });
});
