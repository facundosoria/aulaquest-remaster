/**
 * Answering, reviewing and grading a theoretical attempt. The old screens address a question by
 * `itemVersionId`: in the monolith that is its `position` in the attempt.
 */
import { inject } from '@angular/core';
import {
  Observable,
  catchError,
  concatMap,
  defaultIfEmpty,
  forkJoin,
  from,
  map,
  of,
  switchMap,
  toArray,
} from 'rxjs';

import { onSessionReset } from '../../auth/session-reset';
import { OrganizationScopedStorageService } from '../../organization/organization-scoped-storage.service';
import type { AdapterRoute, Monolith, Page } from '../adapter';
import {
  toFrontCriterion,
  toFrontPayload,
  toFrontResponse,
  toMonolithAnswer,
} from './theory-shapes';

export interface Attempt {
  annulledAt?: string;
  id: string;
  challengeId: string;
  number: number;
  status: 'OPEN' | 'GRADED' | 'CANCELLED';
  expiresAt: string | null;
  closedAt: string | null;
  score: number | null;
  gradingPending: boolean;
}

export interface Question {
  position: number;
  type: string;
  statement: string;
  points: number;
  payload: unknown;
  answer: unknown;
  earned?: number;
  answerKey?: unknown;
  feedback?: string;
}

export interface Review {
  correctionVisible: boolean;
  gradingPending: boolean;
  questions: Question[];
}

interface Grading {
  attemptId: string;
  challengeId: string;
  challengeTitle: string;
  studentId: string;
  submittedAt: string;
  state: string;
}

const OLD = '/api/theoretical-challenge';
const ATTEMPTS = `${OLD}/attempts/:id`;
const API = '/api/v1/theoretical';
const CHALLENGES = '/api/v1/challenges';

/** What was last read or written of each open attempt, to translate and to send only what changed. */
const drafts = new Map<string, Map<number, { type: string; payload: unknown; sent: string }>>();

/** Titles of the challenges of the last correction queue, for the list the page asks by name. */
const titles = new Map<string, string>();

onSessionReset(() => {
  drafts.clear();
  titles.clear();
});

/** The screen writes `cohortId=` in the URL text, which the adapter's `query` does not carry. */
const cohortOf = (url: string): string | null =>
  new URL(url, 'http://monolith').searchParams.get('cohortId');

const attemptOf = (monolith: Monolith, id: string) =>
  monolith.get<Attempt>(`${CHALLENGES}/attempts/${id}`);
const reviewOf = (monolith: Monolith, id: string) =>
  monolith.get<Review>(`${API}/attempts/${id}/review`);

const closed = (a: Attempt) => a.status !== 'OPEN' || a.gradingPending || a.closedAt !== null;

const saved = (questions: Question[]) =>
  questions
    .filter(q => q.answer !== null && q.answer !== undefined)
    .map(q => ({
      itemVersionId: q.position,
      response: toFrontResponse(q.type, q.payload, q.answer),
    }));

/** A closed attempt is read from its review: the questions route only answers while it is open. */
function view(monolith: Monolith, id: string): Observable<unknown> {
  return attemptOf(monolith, id).pipe(
    switchMap(attempt => {
      const questions = closed(attempt)
        ? reviewOf(monolith, id).pipe(map(r => r.questions))
        : monolith.get<Question[]>(`${API}/attempts/${id}/questions`);
      return questions.pipe(map(found => ({ attempt, found })));
    }),
    map(({ attempt, found }) => {
      drafts.set(
        id,
        new Map(
          found.map(q => [
            q.position,
            { type: q.type, payload: q.payload, sent: JSON.stringify(q.answer ?? null) },
          ]),
        ),
      );
      const answers = saved(found);
      return {
        contentId: attempt.challengeId,
        challengeId: attempt.challengeId,
        questions: found.map(q => ({
          itemVersionId: q.position,
          statement: q.statement,
          type: q.type,
          points: q.points,
          payload: toFrontPayload(q.type, q.payload),
        })),
        draft: answers.length ? { answers, savedAt: new Date().toISOString() } : null,
        closesAt: attempt.expiresAt,
        serverTime: new Date().toISOString(),
        onTimeLimit: attempt.expiresAt ? 'SUBMIT' : null,
      };
    }),
  );
}

const statusOf = (a: Attempt) =>
  a.status === 'GRADED'
    ? 'GRADED'
    : a.status === 'CANCELLED'
      ? 'CLOSED_BY_ENGINE'
      : a.gradingPending
        ? 'UNDER_REVIEW'
        : 'OPEN';

function result(monolith: Monolith, id: string): Observable<unknown> {
  return attemptOf(monolith, id).pipe(
    switchMap(attempt =>
      (closed(attempt)
        ? reviewOf(monolith, id).pipe(map(r => r.questions))
        : of<Question[]>([])
      ).pipe(
        map(questions => {
          const status = statusOf(attempt);
          return {
            attemptId: id,
            status,
            submitted: status !== 'OPEN',
            correction:
              status === 'OPEN' ? null : attempt.gradingPending ? 'DEFERRED' : 'IMMEDIATE',
            grade: attempt.score,
            submittedAt: attempt.closedAt,
            // While a teacher grades, only the open answers are pending: the screen counts them.
            items: (attempt.gradingPending
              ? questions.filter(q => q.type === 'OPEN_ANSWER')
              : questions
            ).map(q => ({
              itemVersionId: q.position,
              pointsObtained: q.earned ?? null,
              pointsPossible: q.points,
            })),
            manuallyAdjusted: false,
          };
        }),
      ),
    ),
  );
}

/** An emptied answer is sent as the empty one of its type; the types without one keep the last. */
const EMPTY_ANSWERS: Record<string, unknown> = {
  MULTIPLE_CHOICE: { selected: [] },
  SHORT_ANSWER: { text: '' },
  OPEN_ANSWER: { text: '' },
  MATCHING: { pairs: {} },
  ORDERING: { order: [] },
};

function saveDraft(
  monolith: Monolith,
  id: string,
  answers: { itemVersionId: number; response: unknown }[],
): Observable<unknown> {
  const known = drafts.has(id) ? of(null) : view(monolith, id);
  return known.pipe(
    switchMap(() => {
      const questions = drafts.get(id)!;
      const given = new Map(answers.map(a => [a.itemVersionId, a.response]));
      const changes = [...questions].flatMap(([position, q]) => {
        const answer = given.has(position)
          ? toMonolithAnswer(q.type, q.payload, given.get(position))
          : q.sent === 'null'
            ? null
            : (EMPTY_ANSWERS[q.type] ?? null);
        const text = JSON.stringify(answer);
        return answer === null || text === q.sent ? [] : [{ position, q, answer, text }];
      });
      return from(changes).pipe(
        concatMap(change =>
          monolith
            .put(`${API}/attempts/${id}/answers/${change.position}`, { answer: change.answer })
            .pipe(map(() => (change.q.sent = change.text))),
        ),
        toArray(),
        map(() => ({ savedAt: new Date().toISOString() })),
      );
    }),
  );
}

// --- Grading by hand -------------------------------------------------------------------------------

/**
 * The monolith grades every open question of an attempt at once and the screen settles one at a time:
 * the scores wait here until the attempt has all of them.
 */
const HELD = ['monolith', 'grading'] as const;
type Held = Record<string, Record<string, { points: number; feedback?: string }>>;
/** Kept under the account that graded: the next person on the tab never sees it. */
const held = (storage: OrganizationScopedStorageService): Held => {
  try {
    return JSON.parse(storage.getSessionItem(...HELD) ?? '{}') as Held;
  } catch {
    return {};
  }
};

const openOf = (review: Review) =>
  review.questions.filter(
    q => q.type === 'OPEN_ANSWER' && !!(q.answer as { text?: string } | null)?.text?.trim(),
  );

function pending(
  monolith: Monolith,
  storage: OrganizationScopedStorageService,
  cohortId: string,
): Observable<unknown[]> {
  return monolith.get<Page<Grading>>(`${API}/cohorts/${cohortId}/gradings`, { size: 100 }).pipe(
    switchMap(page => {
      page.items.forEach(g => titles.set(g.challengeId, g.challengeTitle));
      const each = page.items.map(grading =>
        reviewOf(monolith, grading.attemptId).pipe(
          map(review =>
            openOf(review)
              .filter(q => !held(storage)[grading.attemptId]?.[q.position])
              .map(q => ({
                correctionId: `${grading.attemptId}.${q.position}`,
                contentId: grading.challengeId,
                challengeId: grading.challengeId,
                statement: q.statement,
                instructions: (q.payload as { instructions?: string } | null)?.instructions ?? null,
                rubric: (q.answerKey as { rubric?: string } | null)?.rubric ?? null,
                points: q.points,
                answer: (q.answer as { text: string }).text,
                gradeScale: 100,
                studentId: grading.studentId,
                dueSoon: false,
              })),
          ),
        ),
      );
      return each.length ? forkJoin(each) : of([]);
    }),
    map(lists => lists.flat()),
  );
}

function settle(
  monolith: Monolith,
  storage: OrganizationScopedStorageService,
  correctionId: string,
  body: Record<string, unknown>,
): Observable<unknown> {
  const [attemptId, position] = correctionId.split('.');
  const points = Number(body['points']);
  const feedback = body['teacherFeedback'] as string | undefined;
  const account = storage.scope();
  return reviewOf(monolith, attemptId).pipe(
    switchMap(review => {
      const all = held(storage);
      const scores = { ...all[attemptId], [position]: { points, feedback } };
      const complete = openOf(review).every(q => scores[q.position]);
      const answer = { correctionId, pointsObtained: points, challengeGraded: complete };
      const keep = () => {
        if (complete) delete all[attemptId];
        else all[attemptId] = scores;
        // An answer that arrives after the account changed is not saved under the new one.
        if (storage.scope() === account) storage.setSessionItem(...HELD, JSON.stringify(all));
        return answer;
      };
      if (!complete) return of(keep());
      return monolith
        .put(`${API}/attempts/${attemptId}/grading`, {
          scores: openOf(review).map(q => ({ position: q.position, ...scores[q.position] })),
        })
        .pipe(map(keep));
    }),
  );
}

export const THEORY_ATTEMPT_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: `${ATTEMPTS}/student-view`,
    handle: ({ path }, monolith) => view(monolith, path['id']),
  },
  {
    method: 'PUT',
    path: `${ATTEMPTS}/draft`,
    handle: ({ path, body }, monolith) =>
      saveDraft(
        monolith,
        path['id'],
        body['answers'] as { itemVersionId: number; response: unknown }[],
      ),
  },
  // Integrity telemetry does not exist in the monolith.
  { method: 'POST', path: `${ATTEMPTS}/telemetry`, handle: () => of({ accepted: 0 }) },
  {
    method: 'POST',
    path: `${ATTEMPTS}/submit`,
    handle: ({ path }, monolith) =>
      monolith
        .post(`${CHALLENGES}/attempts/${path['id']}/submit`)
        .pipe(switchMap(() => result(monolith, path['id']))),
  },
  {
    method: 'GET',
    path: `${ATTEMPTS}/result`,
    handle: ({ path }, monolith) => result(monolith, path['id']),
  },
  {
    method: 'GET',
    path: `${ATTEMPTS}/review`,
    handle: ({ path }, monolith) =>
      forkJoin([reviewOf(monolith, path['id']), attemptOf(monolith, path['id'])]).pipe(
        map(([review, attempt]) => ({
          annulled: !!attempt.annulledAt,
          answersRevealed: review.correctionVisible,
          correctionVisible: review.correctionVisible,
          submittedAnswersVisible: true,
          questions: review.questions.map(q => ({
            itemVersionId: q.position,
            teacherFeedback: q.feedback ?? null,
            correctAnswer:
              q.answerKey === undefined
                ? undefined
                : toFrontCriterion(q.type, q.payload, q.answerKey),
          })),
        })),
      ),
  },
  {
    method: 'GET',
    path: `${OLD}/corrections/pending`,
    handle: ({ original }, monolith) => {
      const cohortId = cohortOf(original.urlWithParams);
      return cohortId
        ? pending(monolith, inject(OrganizationScopedStorageService), cohortId)
        : of([]);
    },
  },
  {
    method: 'GET',
    path: `${OLD}/corrections/pending/count`,
    handle: ({ original }, monolith) => {
      const cohortId = cohortOf(original.urlWithParams);
      if (!cohortId) return of([]);
      return monolith.get<Page<Grading>>(`${API}/cohorts/${cohortId}/gradings`, { size: 100 }).pipe(
        map(page => {
          const byChallenge = new Map<string, number>();
          page.items.forEach(g =>
            byChallenge.set(g.challengeId, (byChallenge.get(g.challengeId) ?? 0) + 1),
          );
          return [...byChallenge].map(([id, count]) => ({
            contentId: id,
            challengeId: id,
            pending: count,
            nextDueAt: null,
          }));
        }),
        catchError(() => of([])),
        defaultIfEmpty([]),
      );
    },
  },
  {
    method: 'POST',
    path: `${OLD}/corrections/:id`,
    handle: ({ path, body }, monolith) =>
      settle(monolith, inject(OrganizationScopedStorageService), path['id'], body),
  },
  // No appeals, and the challenge titles come with the queue itself.
  { method: 'GET', path: `${OLD}/attempts/:attemptId/appeals`, handle: () => of([]) },
  { method: 'GET', path: `${OLD}/corrections/appeals`, handle: () => of([]) },
  {
    method: 'GET',
    path: '/api/engine-challenge/challenges',
    handle: () => {
      const content = [...titles].map(([id, title]) => ({ id, title }));
      return of({ content, page: 0, size: 100, totalElements: content.length, totalPages: 1 });
    },
  },
];
