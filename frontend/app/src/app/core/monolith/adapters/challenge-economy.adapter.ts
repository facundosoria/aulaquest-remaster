/** What an attempt moved (coins, lives, items), for the result and review screens of a challenge. */
import { catchError, map, of, switchMap } from 'rxjs';

import type { AdapterRoute, Monolith } from '../adapter';
import type { Account } from './economy.adapter';
import type { Attempt } from './theory-attempts.adapter';

type Settled = Attempt & {
  coinsAwarded: number | null;
  lifeLost: boolean | null;
  lifeRecovered: boolean | null;
};

/** The lives and coins of today. Optional for the screen: without them it shows what it moved. */
const accountNow = (monolith: Monolith, challengeId: string) =>
  monolith.get<{ cohortId: string }>(`/api/v1/challenges/challenges/${challengeId}`).pipe(
    switchMap(challenge =>
      monolith.get<Account>(`/api/v1/economy/cohorts/${challenge.cohortId}/accounts/me`),
    ),
    map(account => ({
      observed_at: new Date().toISOString(),
      current_lives: account.lives,
      reserved_lives: account.reservedLives,
      max_lives: account.maxLives,
      total_balance: Number(account.balance),
    })),
    catchError(() => of(null)),
  );

const pending = { status: 'PENDING' };

export const CHALLENGE_ECONOMY_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: '/api/engine-challenge/attempts/:attemptId/economic-breakdown',
    handle: ({ path }, monolith) =>
      monolith.get<Settled>(`/api/v1/challenges/attempts/${path['attemptId']}`).pipe(
        switchMap(attempt => {
          // Cancelled or annulled: the attempt no longer says what stayed moved.
          if (attempt.status === 'CANCELLED') {
            return of({ attempt_id: attempt.id, source: 'UNAVAILABLE' });
          }
          // The monolith settles with the grade, so until then nothing has moved.
          if (attempt.status !== 'GRADED') {
            return of({
              attempt_id: attempt.id,
              source: 'PENDING_CLOSURE',
              lives: pending,
              coins: pending,
              items: pending,
            });
          }
          return accountNow(monolith, attempt.challengeId).pipe(
            map(now => ({
              attempt_id: attempt.id,
              source: 'ACCOUNTING',
              lives: {
                status: 'CONFIRMED',
                net_life_delta: attempt.lifeLost ? -1 : attempt.lifeRecovered ? 1 : 0,
              },
              coins: { status: 'CONFIRMED', net_amount: attempt.coinsAwarded ?? 0 },
              // No attempt of the monolith spends an item.
              items: { status: 'CONFIRMED', summary: [], entries: [] },
              account_now: now,
            })),
          );
        }),
      ),
  },
];
