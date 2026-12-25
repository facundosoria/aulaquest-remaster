import { firstValueFrom, of } from 'rxjs';
import { describe, expect, it } from 'vitest';

import { parseAttemptEconomicBreakdown } from '../../../features/challenges/data-access/attempt-economic-breakdown.models';
import type { Monolith } from '../adapter';
import { CHALLENGE_ECONOMY_ROUTES } from './challenge-economy.adapter';

const answer = (attempt: Record<string, unknown>) => {
  const monolith = {
    get: (url: string) =>
      of(
        url.includes('/attempts/')
          ? { id: 'a1', challengeId: 'c1', ...attempt }
          : url.includes('/accounts/me')
            ? { balance: 490, lives: 2, reservedLives: 0, maxLives: 3 }
            : { cohortId: 'k1' },
      ),
  } as unknown as Monolith;
  return firstValueFrom(
    CHALLENGE_ECONOMY_ROUTES[0].handle({ path: { attemptId: 'a1' } } as never, monolith),
  ).then(body => parseAttemptEconomicBreakdown(body, { expectedAttemptId: 'a1' }));
};

describe('challenge economy adapter', () => {
  it('confirms the coins and the lost life of a graded attempt', async () => {
    const state = await answer({ status: 'GRADED', coinsAwarded: 0, lifeLost: true });
    expect(state).toMatchObject({
      kind: 'parsed',
      breakdown: {
        source: 'ACCOUNTING',
        lives: { status: 'CONFIRMED', netLifeDelta: -1 },
        coins: { status: 'CONFIRMED', netAmount: 0 },
        items: { status: 'CONFIRMED', summary: [] },
        accountNow: { currentLives: 2, maxLives: 3, totalBalance: 490 },
      },
    });
  });

  it('leaves every block pending while the attempt has no grade', async () => {
    const state = await answer({ status: 'OPEN' });
    expect(state).toMatchObject({ kind: 'parsed', breakdown: { source: 'PENDING_CLOSURE' } });
  });

  it('does not say what a cancelled attempt moved', async () => {
    const state = await answer({ status: 'CANCELLED' });
    expect(state).toMatchObject({ kind: 'parsed', breakdown: { source: 'UNAVAILABLE' } });
  });
});
