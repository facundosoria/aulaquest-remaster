import { map, of, switchMap } from 'rxjs';

import { springPage, type AdapterRoute, type Monolith, type Page } from '../adapter';

/** `CohortResponse` of the monolith. */
export interface Cohort {
  id: string;
  courseBase: { id: string; name: string };
  displayName: string | null;
  status: 'DRAFT' | 'ACTIVE' | 'ARCHIVED';
  startDate: string;
  endDate: string;
  enrollmentStartDate: string | null;
  enrollmentDeadline: string | null;
  maxStudents: number | null;
  invitationCode: string | null;
  myRole: 'GESTOR' | 'PROFESSOR' | 'PROFESSOR_READ_ONLY' | 'STUDENT' | null;
}

export interface Professor {
  accountId: string;
  firstNames: string | null;
  lastNames: string | null;
  email: string | null;
  role: 'GESTOR' | 'PROFESSOR' | 'PROFESSOR_READ_ONLY';
  assignedAt: string;
}

export interface Enrollment {
  id: string;
  cohortId: string;
  accountId: string;
  studentNumber: string;
  status: 'PENDING' | 'VALIDATED' | 'REJECTED';
  enrolledAt: string;
  finalStatus: string | null;
  active: boolean;
}

export const COHORTS = '/api/v1/courses/cohorts';
const OLD = '/api/course/course-cohorts';

/** The cohort as the old screens read it: its own name and enrollment rules live in `settings`. */
export function cohortOf(cohort: Cohort) {
  const settings: Record<string, unknown> = {};
  if (cohort.displayName) settings['displayName'] = cohort.displayName;
  if (cohort.enrollmentStartDate) settings['enrollmentStartDate'] = cohort.enrollmentStartDate;
  if (cohort.enrollmentDeadline) settings['enrollmentDeadline'] = cohort.enrollmentDeadline;
  if (cohort.maxStudents) settings['maxStudents'] = cohort.maxStudents;
  return {
    id: cohort.id,
    courseBaseId: cohort.courseBase.id,
    courseBaseName: cohort.courseBase.name,
    status: cohort.status,
    startDate: cohort.startDate,
    endDate: cohort.endDate,
    ...(cohort.myRole && cohort.myRole !== 'STUDENT' ? { professorRole: cohort.myRole } : {}),
    ...(cohort.invitationCode ? { invitationCode: cohort.invitationCode } : {}),
    settings,
    // The monolith has no AI per course: nothing waits for a calibration.
    aiEnabled: false,
  };
}

const fullName = (firstNames: string | null, lastNames: string | null): string =>
  `${firstNames ?? ''} ${lastNames ?? ''}`.trim();

/** The monolith does not search cohorts: with a term, the first hundred are filtered here. */
function listCohorts(monolith: Monolith, params: { get(name: string): string | null }) {
  const page = Number(params.get('page') ?? 0);
  const size = Number(params.get('size') ?? 10);
  const status = params.get('status');
  const search = params.get('search')?.trim().toLowerCase();
  return monolith
    .get<Page<Cohort>>(COHORTS, {
      status,
      page: search ? 0 : page,
      size: search ? 100 : Math.min(size, 100),
    })
    .pipe(
      map(found => {
        if (!search) return springPage(found, cohortOf);
        const matching = found.items.filter(c =>
          `${c.displayName ?? ''} ${c.courseBase.name}`.toLowerCase().includes(search),
        );
        return springPage(
          {
            items: matching.slice(page * size, (page + 1) * size),
            page,
            size,
            totalItems: matching.length,
          },
          cohortOf,
        );
      }),
    );
}

export const COURSE_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: `${OLD}/me`,
    handle: ({ original }, monolith) => {
      // Some services write the query in the URL and others pass it as params.
      const query = new URLSearchParams(original.urlWithParams.split('?')[1] ?? '');
      return listCohorts(monolith, query);
    },
  },
  {
    method: 'GET',
    path: `${OLD}/:id`,
    handle: ({ path }, monolith) =>
      monolith.get<Cohort>(`${COHORTS}/${path['id']}`).pipe(map(cohortOf)),
  },
  {
    method: 'GET',
    path: `${OLD}/:id/membership`,
    handle: ({ path }, monolith) =>
      monolith.get<Cohort>(`${COHORTS}/${path['id']}`).pipe(
        map(cohort => ({
          courseCohortId: cohort.id,
          // Without a role in it, the monolith only shows the cohort to who sees all of them.
          role: cohort.myRole ?? 'GESTOR',
          canRead: true,
          canWrite: cohort.myRole === 'GESTOR' || cohort.myRole === 'PROFESSOR',
        })),
      ),
  },
  {
    method: 'GET',
    path: `${OLD}/:id/professors`,
    handle: ({ path }, monolith) =>
      monolith.get<Professor[]>(`${COHORTS}/${path['id']}/professors`).pipe(
        map(professors =>
          springPage(
            { items: professors, page: 0, size: 100, totalItems: professors.length },
            p => ({
              id: p.accountId,
              courseCohortId: path['id'],
              professorId: p.accountId,
              rol: p.role,
              activo: true,
              createdAt: p.assignedAt,
              name: fullName(p.firstNames, p.lastNames),
              email: p.email,
            }),
          ),
        ),
      ),
  },
  {
    method: 'GET',
    path: '/api/course/enrollments/me',
    handle: (_, monolith) =>
      monolith.get<Enrollment[]>('/api/v1/courses/enrollments/me').pipe(
        switchMap(enrollments => {
          const current = enrollments.filter(e => e.active && e.status === 'VALIDATED');
          if (current.length === 0) {
            return of({ content: [], page: 0, size: 100, totalElements: 0, totalPages: 0 });
          }
          return monolith.get<Page<Cohort>>(COHORTS, { page: 0, size: 100 }).pipe(
            map(cohorts => {
              const content = current.flatMap(enrollment => {
                const cohort = cohorts.items.find(c => c.id === enrollment.cohortId);
                return cohort
                  ? [
                      {
                        enrollmentId: enrollment.id,
                        cohortId: cohort.id,
                        courseBaseName: cohort.courseBase.name,
                        courseBaseDescription: null,
                        cohortStatus: cohort.status,
                        startDate: cohort.startDate,
                        endDate: cohort.endDate,
                        enrollmentStatus: enrollment.status,
                        enrolledDatetime: enrollment.enrolledAt,
                      },
                    ]
                  : [];
              });
              return {
                content,
                page: 0,
                size: 100,
                totalElements: content.length,
                totalPages: content.length ? 1 : 0,
              };
            }),
          );
        }),
      ),
  },
  // The monolith links no repositories to a cohort.
  { method: 'GET', path: `${OLD}/:id/git`, handle: () => of({}) },
  // The monolith has no surveys: nobody owes one.
  {
    method: 'GET',
    path: '/api/course/students/me/pending-surveys',
    handle: () => of([]),
  },
];
