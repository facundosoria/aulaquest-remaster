/** A teacher reading one delivery and setting its grade: a correction of the attempt's note. */
import { forkJoin, map, switchMap } from 'rxjs';

import type { AdapterRoute, Monolith } from '../adapter';
import type { Attempt, Review } from './theory-attempts.adapter';
import { toFrontCriterion, toFrontPayload, toFrontResponse } from './theory-shapes';

interface Revision {
  kind?: 'CORRECTION' | 'ANNULMENT';
  revision: number;
  reason: string;
  createdAt: string;
  createdBy?: string;
  before: { score: number | null };
  after: { score: number };
}

const OLD = '/api/theoretical-challenge/attempts/:id';
const CHALLENGES = '/api/v1/challenges/attempts';

const revisionsOf = (monolith: Monolith, id: string) =>
  monolith.get<Revision[]>(`${CHALLENGES}/${id}/revisions`);

const outcome = (earned: number | undefined, points: number) =>
  earned === undefined || earned === null
    ? 'PENDING'
    : earned >= points
      ? 'CORRECT'
      : earned > 0
        ? 'PARTIAL'
        : 'INCORRECT';

export const TEACHER_REVIEW_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: `${OLD}/teacher-review`,
    handle: ({ path }, monolith) =>
      forkJoin({
        attempt: monolith.get<Attempt & { annulledAt?: string }>(`${CHALLENGES}/${path['id']}`),
        review: monolith.get<Review>(`/api/v1/theoretical/attempts/${path['id']}/review`),
        revisions: revisionsOf(monolith, path['id']),
      }).pipe(
        // An annulment is not a change of grade: the page says it apart, with its reason.
        map(({ attempt, review, revisions }) => ({
          attempt,
          review,
          changes: revisions.filter(r => r.kind !== 'ANNULMENT'),
        })),
        map(({ attempt, review, changes }) => ({
          attemptId: attempt.id,
          status: attempt.gradingPending ? 'UNDER_REVIEW' : 'GRADED',
          gradeScale: 100,
          answersRevealed: true,
          effectiveGrade: attempt.score,
          manuallyAdjusted: changes.length > 0,
          annulled: !!attempt.annulledAt,
          integrityFlags: [],
          corrections: [],
          rectifications: changes.map(r => ({
            auditId: String(r.revision),
            gradeRevision: r.revision,
            previousGrade: r.before.score,
            newGrade: r.after.score,
            reason: r.reason,
            origin: 'TOTAL_ADJUSTMENT',
            actorId: r.createdBy ?? null,
            rectifiedAt: r.createdAt,
          })),
          questions: review.questions.map(q => {
            const response = toFrontResponse(q.type, q.payload, q.answer);
            const payload = toFrontPayload(q.type, q.payload);
            return {
              position: q.position,
              itemVersionId: q.position,
              statement: q.statement,
              type: q.type,
              answered: response !== undefined,
              studentResponse: response,
              outcome: outcome(q.earned, q.points),
              pointsObtained: q.earned ?? null,
              pointsPossible: q.points,
              correctAnswer: toFrontCriterion(q.type, q.payload, q.answerKey),
              gradingItemVersionId: q.position,
              gradingPayload: payload,
              gradingResponse: response,
              teacherFeedback: q.feedback ?? null,
              aiAssisted: false,
              annulled: false,
              annulmentReason: null,
            };
          }),
        })),
      ),
  },
  {
    method: 'POST',
    path: `${OLD}/teacher-total-grade`,
    handle: ({ path, body }, monolith) =>
      revisionsOf(monolith, path['id']).pipe(
        switchMap(revisions =>
          monolith.post<{ revision: number; after: { score: number } }>(
            `${CHALLENGES}/${path['id']}/corrections`,
            {
              id: crypto.randomUUID(),
              expectedRevision: revisions.length,
              score: body['grade'],
              reason: body['reason'] ?? 'Ajuste del docente sin motivo indicado',
            },
          ),
        ),
        map(done => ({
          grade: done.after.score,
          gradeRevision: done.revision,
          auditId: String(done.revision),
          changed: true,
        })),
      ),
  },
];
