import { inject } from '@angular/core';
import { HttpErrorResponse, HttpResponse } from '@angular/common/http';
import {
  Observable,
  catchError,
  expand,
  forkJoin,
  map,
  of,
  reduce,
  switchMap,
  throwError,
  EMPTY,
} from 'rxjs';

import { TokenStoreService } from '../../services/token-store.service';

import { type AdapterRoute, type Monolith, type Page, springPage } from '../adapter';

/** Participants, student list and invitations of a cohort (steps 15, 16 and 40). */

const API = '/api/v1/courses';
const OLD = '/api/course/course-cohorts/:id';

interface Entry {
  id: string;
  email: string;
  firstNames: string | null;
  lastNames: string | null;
  studentNumber: string | null;
  status: 'NOT_INVITED' | 'QUEUED' | 'INVITED' | 'CANNOT_INVITE' | 'ENROLLED';
}

interface Enrolled {
  id: string;
  accountId: string;
  studentNumber: string | null;
  /** Only the list of a cohort carries who it is. */
  firstNames?: string | null;
  lastNames?: string | null;
  email?: string | null;
  status: 'PENDING' | 'VALIDATED' | 'REJECTED';
  enrolledAt: string;
  active: boolean;
}

interface Staff {
  accountId: string;
  firstNames: string | null;
  lastNames: string | null;
  email: string | null;
  role: string;
  assignedAt: string;
}

interface Account {
  id: string;
  email: string;
  firstNames: string | null;
  lastNames: string | null;
}

interface Participant {
  id: string;
  userId: string;
  firstName?: string;
  lastName?: string;
  fullName?: string;
  email: string;
  role: string;
  status: string;
  enrolledDatetime: string;
  studentNumber?: string;
}

const PAGE = 100;

/** The monolith pages every list and searches none: the screens filter, so all of it is read. */
export function every<T>(
  monolith: Monolith,
  url: string,
  query: Record<string, boolean> = {},
): Observable<T[]> {
  const read = (page: number): Observable<Page<T>> =>
    monolith.get<Page<T>>(url, { ...query, page, size: PAGE });
  return read(0).pipe(
    expand(found =>
      (found.page + 1) * found.size < found.totalItems ? read(found.page + 1) : EMPTY,
    ),
    reduce((all: T[], found) => all.concat(found.items), []),
  );
}

const roster = (monolith: Monolith, cohortId: string): Observable<Entry[]> =>
  every<Entry>(monolith, `${API}/cohorts/${cohortId}/roster`);

const slice = <T>(
  items: T[],
  query: URLSearchParams,
  fallback: number,
): { items: T[]; page: number; size: number; totalItems: number } => {
  const page = Number(query.get('page') ?? 0);
  const size = Number(query.get('size') ?? fallback);
  return {
    items: items.slice(page * size, (page + 1) * size),
    page,
    size,
    totalItems: items.length,
  };
};

const queryOf = (url: string): URLSearchParams => new URLSearchParams(url.split('?')[1] ?? '');

const fullName = (first: string | null | undefined, last: string | null | undefined): string =>
  `${first ?? ''} ${last ?? ''}`.trim();

const contains = (text: string, term: string): boolean =>
  text.toLowerCase().includes(term.toLowerCase());

/** A cohort the caller does not grade answers 403 or 404: it just names nobody. */
function graded(monolith: Monolith, cohortId: string): Observable<Account[]> {
  const read = (page: number): Observable<Page<{ accountId: string } & Account>> =>
    monolith
      .get<{
        students: Page<{ accountId: string } & Account>;
      }>(`/api/v1/challenges/cohorts/${cohortId}/grades`, { page, size: PAGE })
      .pipe(map(sheet => sheet.students));
  return read(0).pipe(
    expand(found =>
      (found.page + 1) * found.size < found.totalItems ? read(found.page + 1) : EMPTY,
    ),
    reduce(
      (all: Account[], found) =>
        all.concat(found.items.map(s => ({ ...s, id: s.accountId, email: '' }))),
      [],
    ),
    catchError(() => of([])),
  );
}

function student(
  enrollment: Enrolled,
  account: Account | undefined,
  entry: Entry | undefined,
): Participant {
  const first = enrollment.firstNames ?? account?.firstNames ?? entry?.firstNames ?? undefined;
  const last = enrollment.lastNames ?? account?.lastNames ?? entry?.lastNames ?? undefined;
  return {
    // The enrollment is what the monolith withdraws and reactivates.
    id: enrollment.id,
    userId: enrollment.accountId,
    firstName: first,
    lastName: last,
    fullName:
      fullName(first, last) ||
      (enrollment.studentNumber ? `Legajo ${enrollment.studentNumber}` : undefined),
    email: [enrollment.email, account?.email, entry?.email].find(Boolean) ?? '',
    role: 'STUDENT',
    status: !enrollment.active
      ? 'WITHDRAWN'
      : enrollment.status === 'VALIDATED'
        ? 'ACTIVE'
        : enrollment.status,
    enrolledDatetime: enrollment.enrolledAt,
    studentNumber: enrollment.studentNumber ?? undefined,
  };
}

/**
 * The screens list a rejected request under no filter. Here it shows with the default one, which
 * asks for pending and validated: otherwise nothing tells why that student cannot ask again.
 */
function listedUnder(status: string, asked: string[] | undefined): boolean {
  if (status !== 'REJECTED') return !asked || asked.includes(status);
  return !!asked && asked.includes('PENDING') && asked.includes('VALIDATED');
}

export function participants(
  monolith: Monolith,
  cohortId: string,
  // A student only reads who teaches: the other lists belong to the staff and answer 403.
  isStudent = false,
): Observable<Participant[]> {
  const refused = <T>(): Observable<T[]> => of([]);
  return forkJoin({
    // The names the grade sheet gives to whoever works on the cohort.
    graded: isStudent ? refused<Account>() : graded(monolith, cohortId),
    staff: monolith.get<Staff[]>(`${API}/cohorts/${cohortId}/professors`),
    // The list leaves the withdrawn out unless they are asked for, and only they can be brought back.
    enrolled: isStudent
      ? refused<Enrolled>()
      : forkJoin(
          [false, true].map(withdrawn =>
            every<Enrolled>(monolith, `${API}/cohorts/${cohortId}/enrollments`, { withdrawn }),
          ),
        ).pipe(
          map(lists => lists.flat()),
          catchError(() => refused<Enrolled>()),
        ),
    entries: isStudent
      ? refused<Entry>()
      : roster(monolith, cohortId).pipe(catchError(() => refused<Entry>())),
    // Who teaches the cohort does not read the accounts: asking would only be refused.
    accounts: isStudent
      ? refused<Account>()
      : monolith.get<{ myRole: string | null }>(`${API}/cohorts/${cohortId}`).pipe(
          switchMap(cohort =>
            cohort.myRole?.startsWith('PROFESSOR')
              ? refused<Account>()
              : every<Account>(monolith, '/api/v1/accounts'),
          ),
          catchError(() => refused<Account>()),
        ),
  }).pipe(
    map(({ graded, staff, enrolled, entries, accounts }) => [
      ...staff.map(person => ({
        id: person.accountId,
        userId: person.accountId,
        firstName: person.firstNames ?? undefined,
        lastName: person.lastNames ?? undefined,
        fullName: fullName(person.firstNames, person.lastNames) || undefined,
        email: person.email ?? '',
        role: person.role,
        status: 'ACTIVE',
        enrolledDatetime: person.assignedAt,
      })),
      ...enrolled.map(enrollment =>
        student(
          enrollment,
          accounts.find(account => account.id === enrollment.accountId) ??
            graded.find(account => account.id === enrollment.accountId),
          entries.find(
            entry => !!enrollment.studentNumber && entry.studentNumber === enrollment.studentNumber,
          ),
        ),
      ),
    ]),
  );
}

const INVITATION_STATUS: Readonly<Record<Entry['status'], string>> = {
  NOT_INVITED: 'NOT_INVITED',
  QUEUED: 'QUEUED',
  INVITED: 'SENT',
  CANNOT_INVITE: 'SKIPPED',
  ENROLLED: 'ENROLLED',
};

const oldEntry = (entry: Entry) => ({
  id: entry.id,
  institutionalEmail: entry.email,
  studentNumber: entry.studentNumber,
  firstName: entry.firstNames,
  lastName: entry.lastNames,
  invitationStatus: INVITATION_STATUS[entry.status],
});

const invite = (monolith: Monolith, cohortId: string, entryIds?: unknown) =>
  monolith.post<{ queued: number }>(
    `${API}/cohorts/${cohortId}/roster/invitations`,
    entryIds ? { entryIds } : {},
  );

interface Imported {
  rows: number;
  added: number;
  duplicated: number;
  rejected: number;
  errors: { row: number; field: string; code: string }[];
}

const ROW_ERRORS: Readonly<Record<string, string>> = {
  COLUMN_COUNT: 'La fila no tiene la misma cantidad de columnas que el encabezado.',
  FORMULA: 'No puede empezar como una fórmula.',
  INVALID_CHARACTER: 'Tiene un carácter que no se admite.',
  REQUIRED: 'Falta el dato.',
  TOO_LONG: 'Es demasiado largo.',
  DUPLICATE: 'Está repetido.',
};

const csv = (entries: Entry[]): Blob => {
  const cell = (value: string | null): string => `"${(value ?? '').replace(/"/g, '""')}"`;
  const lines = entries.map(e =>
    [e.email, e.firstNames, e.lastNames, e.studentNumber].map(cell).join(','),
  );
  return new Blob([['email,first_names,last_names,student_number', ...lines].join('\n')], {
    type: 'text/csv;charset=utf-8',
  });
};

export const ROSTER_ROUTES: readonly AdapterRoute[] = [
  {
    // A teacher leaves the cohort by being unassigned: the monolith keeps no withdrawn staff.
    method: 'PATCH',
    path: `${OLD}/professors/:accountId`,
    handle: ({ path }, monolith) =>
      monolith.send('DELETE', `${API}/cohorts/${path['id']}/professors/${path['accountId']}`),
  },
  {
    method: 'GET',
    path: `${OLD}/participants`,
    handle: ({ path, original }, monolith) => {
      const query = queryOf(original.urlWithParams);
      const role = query.get('role');
      const statuses = query.get('status')?.split(',');
      const search = query.get('search') ?? '';
      const isStudent = inject(TokenStoreService).roles().includes('STUDENT');
      return participants(monolith, path['id'], isStudent).pipe(
        map(all =>
          springPage(
            slice(
              all.filter(
                p =>
                  (!role || p.role === role) &&
                  listedUnder(p.status, statuses) &&
                  contains(`${p.fullName ?? ''} ${p.email}`, search),
              ),
              query,
              PAGE,
            ),
          ),
        ),
      );
    },
  },
  {
    method: 'GET',
    path: `${OLD}/students`,
    handle: ({ path, original }, monolith) => {
      const query = queryOf(original.urlWithParams);
      const status = query.get('invitationStatus');
      const search = query.get('search') ?? '';
      return roster(monolith, path['id']).pipe(
        map(entries =>
          springPage(
            slice(
              entries
                .map(oldEntry)
                .filter(
                  e =>
                    (!status || e.invitationStatus === status) &&
                    contains(e.institutionalEmail, search),
                ),
              query,
              20,
            ),
          ),
        ),
      );
    },
  },
  {
    method: 'GET',
    path: `${OLD}/student-roster`,
    handle: ({ path }, monolith) => roster(monolith, path['id']).pipe(map(csv)),
  },
  {
    method: 'GET',
    path: `${OLD}/invitations/summary`,
    handle: ({ path }, monolith) =>
      roster(monolith, path['id']).pipe(
        map(entries => {
          const counts: Record<string, number> = {};
          for (const entry of entries) {
            const status = INVITATION_STATUS[entry.status];
            counts[status] = (counts[status] ?? 0) + 1;
          }
          return {
            total: entries.length,
            counts,
            expiredCount: 0,
            registrationAlertDays: null,
            unfinishedAfterAlertDays: 0,
          };
        }),
      ),
  },
  {
    method: 'POST',
    path: `${OLD}/invitations/send`,
    handle: ({ path }, monolith) =>
      invite(monolith, path['id']).pipe(map(sent => ({ invited: sent.queued }))),
  },
  {
    method: 'POST',
    path: `${OLD}/invitations/resend`,
    handle: ({ path, body }, monolith) =>
      invite(monolith, path['id'], body['rosterEntryIds']).pipe(
        map(sent => ({ resent: sent.queued, rejected: [] })),
      ),
  },
  {
    method: 'POST',
    path: `${OLD}/student-roster/entries`,
    handle: ({ path, body }, monolith) =>
      monolith
        .post<Entry>(`${API}/cohorts/${path['id']}/roster`, {
          email: body['institutionalEmail'],
          firstNames: body['firstName'],
          lastNames: body['lastName'],
        })
        .pipe(
          map(entry => new HttpResponse({ status: 201, body: oldEntry(entry) })),
          catchError((error: unknown) => {
            if (!(error instanceof HttpErrorResponse) || error.status !== 409) {
              return throwError(() => error);
            }
            // The screens count a repeated address apart, and know it by this code.
            return throwError(
              () =>
                new HttpErrorResponse({
                  status: 409,
                  error: { ...(error.error as object), code: 'COURSE_STUDENT_ALREADY_ENROLLED' },
                }),
            );
          }),
        ),
  },
  {
    method: 'POST',
    path: `${OLD}/student-template`,
    handle: ({ path, original }, monolith) => {
      const file = (original.body as FormData).get('file') as File;
      return monolith
        .post<Imported>(
          `${API}/cohorts/${path['id']}/roster/import`,
          new Blob([file], { type: 'text/csv' }),
        )
        .pipe(
          map(done => ({
            processedCount: done.rows,
            addedCount: done.added,
            duplicateCount: done.duplicated,
            rejectedCount: done.rejected,
            errors: done.errors.map(error => ({
              rowNumber: error.row,
              field: error.field,
              message: ROW_ERRORS[error.code] ?? error.code,
            })),
          })),
        );
    },
  },
];
