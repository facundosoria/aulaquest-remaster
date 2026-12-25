import { map } from 'rxjs';

import type { AdapterRoute } from '../adapter';

/** The part of `GradesheetResponse.Row` the screens before an attempt read. */
export interface OwnGradeRow {
  accountId: string;
  finalScore: number | null;
  finalGradeStatus: 'NOT_STARTED' | 'IN_PROGRESS' | 'APPROVED' | 'FAILED';
  cells: {
    challengeId: string;
    title?: string;
    mandatory?: boolean;
    status: 'NOT_STARTED' | 'IN_PROGRESS' | 'PASSED' | 'FAILED';
    countedScore: number | null;
    attemptId: string | null;
    attempts: number;
    gradingPending: boolean;
  }[];
}

/**
 * The own grade, for the attempts already used in a challenge. Only what the monolith knows: it has
 * no list of attempts, rule or rewards here.
 */
export const GRADE_BREAKDOWN_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: '/api/engine-challenge/courses/:id/students/me/grade/breakdown',
    handle: ({ path }, monolith) =>
      monolith.get<OwnGradeRow>(`/api/v1/challenges/cohorts/${path['id']}/grades/me`).pipe(
        map(row => ({
          studentId: row.accountId,
          finalScore: row.finalScore,
          status: row.finalGradeStatus,
          challenges: row.cells.map(cell => ({
            challengeId: cell.challengeId,
            title: cell.title ?? null,
            mandatory: cell.mandatory ?? null,
            status: cell.status === 'PASSED' ? 'COMPLETED' : cell.status,
            countedScore: cell.countedScore,
            countedAttemptId: cell.attemptId,
            attemptsUsed: cell.attempts,
            pendingCorrection: cell.gradingPending,
            attempts: [],
          })),
        })),
      ),
  },
];
