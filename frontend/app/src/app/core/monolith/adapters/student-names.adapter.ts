/**
 * The names the staff screens ask by account id. The monolith has no directory: the names come from
 * the grade sheet of the cohorts the caller works on. A student gets none.
 */
import {
  EMPTY,
  Observable,
  catchError,
  concatMap,
  expand,
  from,
  last,
  map,
  of,
  reduce,
  scan,
  switchMap,
  takeWhile,
} from 'rxjs';

import type { AdapterRoute, Monolith, Page } from '../adapter';

interface Named {
  accountId: string;
  firstNames: string;
  lastNames: string;
}

interface Gradesheet {
  students: Page<Named>;
}

const sheet = (monolith: Monolith, cohortId: string): Observable<Named[]> => {
  const page = (index: number): Observable<Page<Named>> =>
    monolith
      .get<Gradesheet>(`/api/v1/challenges/cohorts/${cohortId}/grades`, { page: index, size: 100 })
      .pipe(map(body => body.students));
  return page(0).pipe(
    expand(p => ((p.page + 1) * p.size < p.totalItems ? page(p.page + 1) : EMPTY)),
    reduce((all: Named[], p) => [...all, ...p.items], []),
    // A cohort the caller does not work on answers 403 or 404: it just names nobody.
    catchError(() => of([])),
  );
};

/** Walks the cohorts one by one and stops as soon as every id has a name. */
function search(monolith: Monolith, ids: readonly string[]): Observable<Map<string, Named>> {
  return monolith.get<Page<{ id: string }>>('/api/v1/courses/cohorts', { size: 100 }).pipe(
    switchMap(cohorts => from(cohorts.items)),
    concatMap(cohort => sheet(monolith, cohort.id)),
    scan((found, students) => {
      for (const student of students) {
        if (ids.includes(student.accountId)) found.set(student.accountId, student);
      }
      return found;
    }, new Map<string, Named>()),
    takeWhile(found => found.size < ids.length, true),
    last(null, new Map<string, Named>()),
  );
}

export const STUDENT_NAME_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'POST',
    path: '/api/users/profile/mini/by-ids',
    handle: ({ body }, monolith) => {
      const ids = body['userIds'] as string[];
      return monolith.get<{ permissions: string[] }>('/api/v1/auth/me').pipe(
        switchMap(me =>
          me.permissions.includes('challenges.results.read')
            ? search(monolith, ids)
            : of(new Map<string, Named>()),
        ),
        map(found =>
          ids.map(id => ({
            id,
            found: found.has(id),
            firstNames: found.get(id)?.firstNames ?? null,
            lastNames: found.get(id)?.lastNames ?? null,
          })),
        ),
      );
    },
  },
];
