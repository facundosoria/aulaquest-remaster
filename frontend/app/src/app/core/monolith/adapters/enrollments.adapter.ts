import { inject } from '@angular/core';
import { map, switchMap, type Observable } from 'rxjs';

import { type AdapterRoute, type Monolith, springPage } from '../adapter';
import { I18nPort } from '../../i18n';
import { studentNumberLabel } from '../student-number-label';
import { every, participants } from './roster.adapter';

/** Enrollments of a cohort: approve, withdraw and the final status (steps 40 and 41). */

const API = '/api/v1/courses';

interface Enrollment {
  id: string;
  cohortId: string;
  accountId: string;
  studentNumber: string | null;
  status: string;
  type: string;
  enrolledAt: string;
  decisionReason: string | null;
  finalStatus: string | null;
  active: boolean;
  /** Only the list of a cohort carries who it is. */
  firstNames?: string | null;
  lastNames?: string | null;
  email?: string | null;
}

const named = (e: Enrollment, i18n: I18nPort | null): string | undefined =>
  [`${e.firstNames ?? ''} ${e.lastNames ?? ''}`.trim(), e.email].find(Boolean) ??
  studentNumberLabel(i18n, e.studentNumber);

const oldEnrollment = (e: Enrollment, label?: string): Record<string, unknown> => ({
  id: e.id,
  courseCohortId: e.cohortId,
  studentId: e.accountId,
  studentNumber: e.studentNumber ?? undefined,
  // The screens name a row by this: the name when it is known.
  institutionalEmail: label,
  status: e.status,
  enrollmentType: e.type,
  finalAcademicStatus: e.finalStatus ?? undefined,
  decisionReason: e.decisionReason ?? undefined,
  active: e.active,
  createdAt: e.enrolledAt,
});

const decide =
  (verb: 'approve' | 'reject' | 'withdraw' | 'reactivate'): AdapterRoute['handle'] =>
  ({ path, body }, monolith) =>
    monolith
      .post<Enrollment>(
        `${API}/enrollments/${path['id']}/${verb}`,
        verb === 'reactivate' ? {} : { reason: body['reason'] },
      )
      .pipe(map(enrollment => oldEnrollment(enrollment)));

const names = (
  monolith: Monolith,
  cohortId: string,
  i18n: I18nPort | null,
): Observable<Map<string, string>> =>
  participants(monolith, cohortId, false, i18n).pipe(
    map(known => new Map(known.map(p => [p.id, p.fullName ?? p.email]))),
  );

const list = (
  monolith: Monolith,
  cohortId: string,
  status: string | null,
  i18n: I18nPort | null,
): Observable<Record<string, unknown>[]> =>
  every<Enrollment>(monolith, `${API}/cohorts/${cohortId}/enrollments`).pipe(
    map(rows =>
      rows
        .filter(row => !status || row.status === status)
        .map(row => oldEnrollment(row, named(row, i18n))),
    ),
  );

export const ENROLLMENT_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: '/api/course/course-cohorts/:id/enrollments',
    handle: ({ path, original }, monolith) =>
      list(
        monolith,
        path['id'],
        original.params.get('status'),
        inject(I18nPort, { optional: true }),
      ).pipe(
        map(rows => {
          const page = Number(original.params.get('page') ?? 0);
          const size = Number(original.params.get('size') ?? 100);
          return springPage({
            items: rows.slice(page * size, (page + 1) * size),
            page,
            size,
            totalItems: rows.length,
          });
        }),
      ),
  },
  {
    method: 'PUT',
    path: '/api/course/course-cohorts/:id/final-academic-statuses',
    handle: ({ path, body }, monolith) => {
      // Read now: the answer arrives outside the injection context.
      const i18n = inject(I18nPort, { optional: true });
      return (
        monolith
          .put<{ items: Enrollment[] }>(`${API}/cohorts/${path['id']}/final-statuses`, {
            items: (body['items'] as { enrollmentId: string; finalAcademicStatus: string }[]).map(
              item => ({ enrollmentId: item.enrollmentId, status: item.finalAcademicStatus }),
            ),
          })
          // The panel replaces its rows with these: they keep the name the list gave them.
          .pipe(
            switchMap(done =>
              names(monolith, path['id'], i18n).pipe(
                map(known => ({ items: done.items.map(e => oldEnrollment(e, known.get(e.id))) })),
              ),
            ),
          )
      );
    },
  },
  {
    method: 'POST',
    path: '/api/course/enrollments/:id/approve-exception',
    handle: decide('approve'),
  },
  { method: 'POST', path: '/api/course/enrollments/:id/reject', handle: decide('reject') },
  { method: 'POST', path: '/api/course/enrollments/:id/withdraw', handle: decide('withdraw') },
  { method: 'POST', path: '/api/course/enrollments/:id/reactivate', handle: decide('reactivate') },
];
