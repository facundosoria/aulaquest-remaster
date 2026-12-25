/** Before an attempt: the intro of the challenge, the gate and opening it. */
import { forkJoin, map, of } from 'rxjs';

import type { AdapterRoute } from '../adapter';
import type { Attempt } from './theory-attempts.adapter';

interface Challenge {
  id: string;
  title: string;
  description: string | null;
  difficulty: 'BASIC' | 'MEDIUM' | 'ADVANCED';
  retries?: number;
  freeAttemptsLeft?: number | null;
  approvalThreshold: number;
  timeLimitMinutes: number | null;
  dueAt: string | null;
  coins: number | null;
  xp: number | null;
}

const ENGINE = '/api/engine-challenge';
const API = '/api/v1/challenges';

export const ATTEMPT_OPENING_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: `${ENGINE}/courses/:courseId/challenges/:challengeId/intro`,
    handle: ({ path }, monolith) =>
      forkJoin({
        c: monolith.get<Challenge>(`${API}/challenges/${path['challengeId']}`),
        results: monolith.get<{ challengeId: string; status: string }[]>(
          `${API}/cohorts/${path['courseId']}/results/me`,
        ),
      }).pipe(
        map(({ c, results }) => ({
          // A student gets how many free attempts are left, never the configured `retries`.
          freeAttemptsLeft: c.freeAttemptsLeft ?? null,
          alreadyPassed: results.some(r => r.challengeId === c.id && r.status === 'PASSED'),
          challengeId: c.id,
          title: c.title,
          description: c.description,
          type: 'THEORETICAL',
          difficulty: c.difficulty,
          retries: c.retries ?? null,
          timeLimitMinutes: c.timeLimitMinutes,
          dueDate: c.dueAt,
          approvalThreshold: c.approvalThreshold,
          thresholdInclusive: true,
          xp: c.xp,
          coins: c.coins,
          itemsAllowed: false,
          llmAllowed: false,
        })),
      ),
  },
  // What the result screen asks about the attempt it just handed in.
  {
    method: 'GET',
    path: `${ENGINE}/challenges/:challengeId/intentos/:attemptId`,
    handle: ({ path }, monolith) =>
      monolith
        .get<
          Attempt & {
            passed: boolean | null;
            coinsAwarded: number | null;
            xpAwarded: number | null;
          }
        >(`${API}/attempts/${path['attemptId']}`)
        .pipe(
          map(a => ({
            attemptId: a.id,
            challengeId: a.challengeId,
            attemptNumber: a.number,
            status: a.gradingPending
              ? 'PENDING_MANUAL'
              : a.status === 'OPEN'
                ? 'STARTED'
                : 'COMPLETED',
            startedAt: null,
            submittedAt: a.closedAt,
            completedAt: a.gradingPending ? null : a.closedAt,
            score: a.score,
            verdict: a.passed === null ? null : a.passed ? 'PASSED' : 'FAILED',
            experience: a.xpAwarded,
            coins: a.coinsAwarded,
          })),
        ),
  },
  // The monolith settles the life with the grade: nothing to wait for unless a teacher has to grade.
  {
    method: 'GET',
    path: `${ENGINE}/attempts/:attemptId/life-outcome`,
    handle: ({ path }, monolith) =>
      monolith
        .get<Attempt & { lifeLost: boolean | null }>(`${API}/attempts/${path['attemptId']}`)
        .pipe(
          map(a => {
            if (a.gradingPending || a.status === 'OPEN') {
              return {
                attempt_id: a.id,
                status: 'PENDING',
                pending_reason: a.gradingPending ? 'AWAITING_MANUAL_CORRECTION' : 'NOT_SETTLED',
              };
            }
            return {
              attempt_id: a.id,
              status: a.lifeLost ? 'CONFIRMED_LOSS' : 'CONFIRMED_NO_LOSS',
              life_delta: a.lifeLost ? -1 : 0,
            };
          }),
        ),
  },
  // No audiences, attempt lists, worlds nor pets: the screens get the empty answer of each.
  {
    method: 'GET',
    path: '/api/theoretical-challenge/contents/by-challenge/:challengeId/eligibility',
    handle: () => of({ eligible: true, reason: null }),
  },
  {
    method: 'GET',
    path: `${ENGINE}/attempts/me`,
    handle: () => of({ content: [], page: 0, size: 0, totalElements: 0, totalPages: 0 }),
  },
  {
    method: 'GET',
    path: '/api/roadmap/challenges/:challengeId/world',
    handle: () => of({ data: null }),
  },
  { method: 'GET', path: '/api/roadmap/students/me/pet', handle: () => of({ data: null }) },
  // The monolith has no items inside an attempt.
  {
    method: 'GET',
    path: `${ENGINE}/courses/:courseId/challenges/:challengeId/item-policy`,
    handle: () =>
      of({
        itemsAllowed: false,
        allowedItemEffects: [],
        maxItemsPerAttempt: null,
        exam: false,
      }),
  },
  // The gate is the monolith's own answer to opening: a locked challenge says why there.
  {
    method: 'GET',
    path: '/api/roadmap/courses/:courseId/nodes/:nodeId/eligibility',
    handle: () =>
      of({
        data: {
          eligible: true,
          reason: null,
          challengeId: null,
          attemptType: 'NORMAL',
          aiAllowed: false,
        },
      }),
  },
  {
    method: 'POST',
    path: `${ENGINE}/challenges/:challengeId/intentos`,
    handle: ({ path }, monolith) =>
      monolith.post<Attempt>(`${API}/challenges/${path['challengeId']}/attempts`).pipe(
        map(a => ({
          attemptId: a.id,
          challengeId: a.challengeId,
          attemptNumber: a.number,
          status: 'IN_PROGRESS',
          reservedItems: [],
        })),
      ),
  },
];
