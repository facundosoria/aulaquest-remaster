import { describe, expect, it, beforeEach, afterEach } from 'vitest';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { adapterInterceptor } from '../monolith.interceptor';
import { ENROLLMENT_ROUTES } from './enrollments.adapter';
import { ROSTER_ROUTES } from './roster.adapter';

const COHORT = '/api/v1/courses/cohorts/c1';

const enrollment = (id: string, accountId: string, active = true) => ({
  id,
  cohortId: 'c1',
  accountId,
  studentNumber: `L-${id}`,
  status: 'VALIDATED',
  type: 'INVITATION_CODE',
  enrolledAt: '2030-01-01T00:00:00Z',
  decisionReason: null,
  finalStatus: null,
  active,
});

const page = (...items: unknown[]) => ({ items, page: 0, size: 100, totalItems: items.length });

describe('enrollments adapter', () => {
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(
          withInterceptors([adapterInterceptor([...ENROLLMENT_ROUTES, ...ROSTER_ROUTES])]),
        ),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  /** What a professor can read of the people of a cohort: no accounts. */
  function answerPeople(decision = 'VALIDATED'): void {
    // First what the caller is in the cohort: a student may not ask for the staff's lists.
    backend.expectOne(COHORT).flush({ myRole: 'PROFESSOR' });
    backend
      .expectOne(r => r.url === '/api/v1/challenges/cohorts/c1/grades')
      .flush({ students: page({ accountId: 'a1', firstNames: 'Ana', lastNames: 'Paz' }) });
    backend.expectOne(`${COHORT}/professors`).flush([]);
    for (const call of backend.match(r => r.url === `${COHORT}/enrollments`)) {
      const withdrawn = call.request.params.get('withdrawn') === 'true';
      call.flush(
        page(
          withdrawn
            ? enrollment('e2', 'a2', false)
            : { ...enrollment('e1', 'a1'), status: decision },
        ),
      );
    }
    backend.expectOne(r => r.url === `${COHORT}/roster`).flush(page());
  }

  it('names who is in the grade sheet, and keeps the withdrawn so they can come back', () => {
    let answer: { content: Record<string, unknown>[] } | undefined;
    http
      .get<typeof answer>('/api/course/course-cohorts/c1/participants')
      .subscribe(value => (answer = value));

    answerPeople();

    expect(answer?.content.map(p => [p['fullName'], p['status']])).toEqual([
      ['Ana Paz', 'ACTIVE'],
      ['Legajo L-e2', 'WITHDRAWN'],
    ]);
  });

  it('lists a rejected request with the default filter, and under no other', () => {
    const seen: string[][] = [];
    for (const status of ['PENDING,VALIDATED,ACTIVE', 'PENDING']) {
      http
        .get<{ content: { status: string }[] }>(
          `/api/course/course-cohorts/c1/participants?status=${status}`,
        )
        .subscribe(value => seen.push(value.content.map(p => p.status)));
      answerPeople('REJECTED');
    }

    expect(seen).toEqual([['REJECTED'], []]);
  });

  it('saves the final statuses and answers them with the name the panel was showing', () => {
    let answer: { items: Record<string, unknown>[] } | undefined;
    http
      .put<typeof answer>('/api/course/course-cohorts/c1/final-academic-statuses', {
        items: [{ enrollmentId: 'e1', finalAcademicStatus: 'REGULAR' }],
      })
      .subscribe(value => (answer = value));

    const save = backend.expectOne(`${COHORT}/final-statuses`);
    expect(save.request.body).toEqual({ items: [{ enrollmentId: 'e1', status: 'REGULAR' }] });
    save.flush({ items: [{ ...enrollment('e1', 'a1'), finalStatus: 'REGULAR' }] });
    answerPeople();

    expect(answer?.items[0]).toEqual(
      expect.objectContaining({ institutionalEmail: 'Ana Paz', finalAcademicStatus: 'REGULAR' }),
    );
  });

  it('approves an exception with its reason', () => {
    http.post('/api/course/enrollments/e1/approve-exception', { reason: 'Regular' }).subscribe();

    const call = backend.expectOne('/api/v1/courses/enrollments/e1/approve');
    expect(call.request.body).toEqual({ reason: 'Regular' });
    call.flush(enrollment('e1', 'a1'));
  });
});
