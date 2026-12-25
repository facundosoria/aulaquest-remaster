/** Subjects, cohorts and their teachers: what the manager does before there is anything to study. */
import { HttpErrorResponse, HttpResponse } from '@angular/common/http';
import { Observable, catchError, expand, map, of, reduce, throwError, EMPTY } from 'rxjs';

import { springPage, type AdapterRoute, type Monolith, type Page } from '../adapter';
import { COHORTS, cohortOf, type Cohort } from './courses.adapter';

const BASES = '/api/v1/courses/course-bases';
const OLD_BASE = '/api/course/course-base';
const OLD_COHORT = '/api/course/course-cohorts';

/** The monolith has no institutions: the organization is the only one. */
const INSTITUTION = 'organization';

interface CourseBase {
  id: string;
  name: string;
  shortName: string | null;
  shortDescription: string | null;
  longDescription: string | null;
  active: boolean;
  createdAt: string;
}

const baseOf = (base: CourseBase) => ({
  id: base.id,
  institutionId: INSTITUTION,
  name: base.name,
  ...(base.shortName ? { shortName: base.shortName } : {}),
  ...(base.shortDescription ? { shortDescription: base.shortDescription } : {}),
  ...(base.longDescription ? { longDescription: base.longDescription } : {}),
  createdAt: base.createdAt,
  active: base.active,
});

const baseBody = (body: Record<string, unknown>) => ({
  name: body['name'],
  shortName: body['shortName'] ?? null,
  shortDescription: body['shortDescription'] ?? null,
  longDescription: body['longDescription'] ?? null,
});

/** The screens put a taken name on its field, and know which by a name of their own. */
function nameTaken<T>(call: Observable<T>, codeOf: (field: string) => string): Observable<T> {
  return call.pipe(
    catchError((error: unknown) => {
      const body = (error instanceof HttpErrorResponse ? error.error : null) as {
        type?: string;
        errors?: { field?: string }[];
      } | null;
      if (!body?.type?.endsWith('/name-taken')) return throwError(() => error);
      const code = codeOf(body.errors?.[0]?.field ?? '');
      return throwError(
        () =>
          new HttpErrorResponse({
            status: 409,
            url: (error as HttpErrorResponse).url ?? undefined,
            error: { ...body, code, type: `https://tpi.utn.frc/errors/${code}` },
          }),
      );
    }),
  );
}

const baseNameTaken = (field: string): string =>
  field === 'shortName' ? 'COURSE_BASE_SHORT_NAME_TAKEN' : 'COURSE_BASE_NAME_TAKEN';

interface Account {
  id: string;
  email: string;
  firstNames: string;
  lastNames: string;
  role: string;
  status: string;
}

/** Who may be named in a cohort. The monolith does not filter accounts by role: all pages are read. */
function staffDirectory(monolith: Monolith) {
  const fetch = (page: number) =>
    monolith.get<Page<Account>>('/api/v1/accounts', { page, size: 100 });
  return fetch(0).pipe(
    expand(found =>
      (found.page + 1) * found.size < found.totalItems ? fetch(found.page + 1) : EMPTY,
    ),
    reduce((all, found) => [...all, ...found.items], [] as Account[]),
    map(accounts => {
      const items = accounts
        .filter(a => a.status === 'ACTIVE' && a.role !== 'STUDENT')
        .map(a => ({
          id: a.id,
          firstNames: a.firstNames,
          lastNames: a.lastNames,
          email: a.email,
          role: a.role,
          accountStatus: a.status,
        }));
      return { items, page: 0, size: items.length, totalItems: items.length, totalPages: 1 };
    }),
  );
}

const professorsOf = (body: Record<string, unknown>) =>
  ((body['professors'] ?? []) as { professorId: string; role?: string }[]).map(p => ({
    accountId: p.professorId,
    role: p.role ?? 'PROFESSOR',
  }));

function createCohort(monolith: Monolith, body: Record<string, unknown>) {
  const settings = (body['settings'] ?? {}) as Record<string, unknown>;
  return nameTaken(
    monolith.post<Cohort>(COHORTS, {
      courseBaseId: body['courseBaseId'],
      startDate: body['startDate'],
      endDate: body['endDate'],
      displayName: settings['displayName'] ?? null,
      enrollmentStartDate: settings['enrollmentStartDate'] ?? null,
      enrollmentDeadline: settings['enrollmentDeadline'] ?? null,
      maxStudents: settings['maxStudents'] ?? null,
      professors: professorsOf(body),
    }),
    () => 'COURSE_COHORT_NAME_TAKEN',
  ).pipe(map(cohort => new HttpResponse({ status: 201, body: cohortOf(cohort) })));
}

const transition =
  (verb: 'activate' | 'archive' | 'invitation-code'): AdapterRoute['handle'] =>
  ({ path }, monolith) =>
    monolith.post<Cohort>(`${COHORTS}/${path['id']}/${verb}`, {}).pipe(map(cohortOf));

/** The screens know the reasons that block an archive by their own codes. */
const ARCHIVE_CODES: Readonly<Record<string, string>> = {
  MISSING_FINAL_STATUS: 'MISSING_FINAL_ACADEMIC_STATUS',
  PENDING_ENROLLMENTS: 'PENDING_ENROLLMENTS',
};

const archive: AdapterRoute['handle'] = (request, monolith) =>
  transition('archive')(request, monolith).pipe(
    catchError((error: unknown) => {
      if (!(error instanceof HttpErrorResponse) || error.status !== 409) {
        return throwError(() => error);
      }
      const body = error.error as { reason?: string };
      const code = ARCHIVE_CODES[body.reason ?? ''];
      return throwError(() =>
        code ? new HttpErrorResponse({ status: 409, error: { ...body, code } }) : error,
      );
    }),
  );

export const COURSE_ADMIN_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: '/api/course/institution',
    handle: ({ original }) =>
      of({ id: INSTITUTION, name: original.params.get('name') ?? INSTITUTION }),
  },
  {
    method: 'GET',
    path: `${OLD_BASE}/institution/:institutionId`,
    handle: ({ query }, monolith) => {
      const inactive = query.get('include_inactive') ?? query.get('includeInactive');
      return monolith
        .get<Page<CourseBase>>(BASES, {
          page: Number(query.get('page') ?? 0),
          size: Math.min(Number(query.get('size') ?? 100), 100),
          active: inactive === 'true' ? undefined : true,
        })
        .pipe(map(page => springPage(page, baseOf)));
    },
  },
  {
    method: 'POST',
    path: OLD_BASE,
    handle: ({ body }, monolith) =>
      nameTaken(monolith.post<CourseBase>(BASES, baseBody(body)), baseNameTaken).pipe(
        map(base => new HttpResponse({ status: 201, body: baseOf(base) })),
      ),
  },
  {
    method: 'PUT',
    path: `${OLD_BASE}/:id`,
    handle: ({ path, body }, monolith) =>
      nameTaken(
        monolith.put<CourseBase>(`${BASES}/${path['id']}`, baseBody(body)),
        baseNameTaken,
      ).pipe(map(baseOf)),
  },
  {
    method: 'PATCH',
    path: `${OLD_BASE}/:id/deactivate`,
    handle: ({ path }, monolith) => monolith.post(`${BASES}/${path['id']}/deactivate`, {}),
  },
  {
    method: 'PATCH',
    path: `${OLD_BASE}/:id/activate`,
    handle: ({ path }, monolith) =>
      nameTaken(monolith.post(`${BASES}/${path['id']}/activate`, {}), baseNameTaken),
  },
  {
    method: 'GET',
    path: `${OLD_BASE}/:id/course-cohorts`,
    handle: ({ path }, monolith) =>
      monolith
        .get<Page<Cohort>>(COHORTS, { courseBaseId: path['id'], page: 0, size: 100 })
        .pipe(map(page => page.items.map(cohortOf))),
  },
  { method: 'GET', path: '/api/users', handle: (_, monolith) => staffDirectory(monolith) },
  {
    method: 'POST',
    path: OLD_COHORT,
    handle: ({ body }, monolith) => createCohort(monolith, body),
  },
  { method: 'PATCH', path: `${OLD_COHORT}/:id/activate`, handle: transition('activate') },
  { method: 'POST', path: `${OLD_COHORT}/:id/archive`, handle: archive },
  {
    // Only what the monolith keeps of a cohort; a field not sent stays as it is.
    method: 'PATCH',
    path: `${OLD_COHORT}/:id`,
    handle: ({ path, body }, monolith) => {
      const settings = (body['settings'] ?? {}) as Record<string, unknown>;
      return nameTaken(
        monolith
          .send<Cohort>('PATCH', `${COHORTS}/${path['id']}`, {
            body: {
              startDate: body['startDate'],
              endDate: body['endDate'],
              displayName: settings['displayName'],
              enrollmentStartDate: settings['enrollmentStartDate'],
              enrollmentDeadline: settings['enrollmentDeadline'],
              maxStudents: settings['maxStudents'],
            },
          })
          .pipe(map(response => cohortOf(response.body!))),
        () => 'COURSE_COHORT_NAME_TAKEN',
      );
    },
  },
  {
    method: 'POST',
    path: `${OLD_COHORT}/:id/invitation-code`,
    handle: transition('invitation-code'),
  },
  {
    method: 'PUT',
    path: `${OLD_COHORT}/:id/invitation-code`,
    handle: ({ path, body }, monolith) =>
      monolith
        .put<Cohort>(`${COHORTS}/${path['id']}/invitation-code`, { code: body['invitationCode'] })
        .pipe(map(cohortOf)),
  },
  {
    method: 'PATCH',
    path: `${OLD_COHORT}/:id/deactivate`,
    handle: ({ path }, monolith) => monolith.send('DELETE', `${COHORTS}/${path['id']}`),
  },
  {
    // The assignment modal sends one teacher per request.
    method: 'POST',
    path: `${OLD_COHORT}/:id/professors`,
    handle: ({ path, body }, monolith) =>
      monolith.post(`${COHORTS}/${path['id']}/professors`, {
        accountId: body['professorId'],
        role: body['rol'],
      }),
  },
];
