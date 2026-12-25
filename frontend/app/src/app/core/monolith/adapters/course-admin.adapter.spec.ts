import { describe, expect, it, beforeEach, afterEach } from 'vitest';
import {
  HttpClient,
  HttpErrorResponse,
  provideHttpClient,
  withInterceptors,
} from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { adapterInterceptor } from '../monolith.interceptor';
import { COURSE_ADMIN_ROUTES } from './course-admin.adapter';

const COHORTS = '/api/v1/courses/cohorts';

const cohort = {
  id: 'c1',
  courseBase: { id: 'b1', name: 'Algebra' },
  displayName: 'Noche',
  status: 'DRAFT',
  startDate: '2030-01-01',
  endDate: '2030-05-01',
  enrollmentStartDate: null,
  enrollmentDeadline: null,
  maxStudents: 30,
  invitationCode: null,
  myRole: 'GESTOR',
};

describe('course admin adapter', () => {
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(COURSE_ADMIN_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  const failure = (call: {
    subscribe: (o: { error: (e: HttpErrorResponse) => void }) => unknown;
  }): (() => Record<string, unknown>) => {
    let problem: Record<string, unknown> = {};
    call.subscribe({ error: e => (problem = e.error as Record<string, unknown>) });
    return () => problem;
  };

  it('names the field of a subject name that is taken', () => {
    const problem = failure(http.post('/api/course/course-base', { name: 'Algebra' }));

    const call = backend.expectOne('/api/v1/courses/course-bases');
    expect(call.request.body).toEqual({
      name: 'Algebra',
      shortName: null,
      shortDescription: null,
      longDescription: null,
    });
    call.flush(
      { type: 'urn:aulaquest:problem:name-taken', errors: { shortName: 'En uso' } },
      { status: 409, statusText: 'Conflict' },
    );

    expect(problem()['code']).toBe('COURSE_BASE_SHORT_NAME_TAKEN');
  });

  it('creates a cohort with its settings flattened and its teachers by account', () => {
    let status = 0;
    http
      .post(
        '/api/course/course-cohorts',
        {
          courseBaseId: 'b1',
          startDate: '2030-01-01',
          endDate: '2030-05-01',
          settings: { displayName: 'Noche', maxStudents: 30 },
          professors: [{ professorId: 'a1' }],
        },
        { observe: 'response' },
      )
      .subscribe(response => (status = response.status));

    const call = backend.expectOne(COHORTS);
    expect(call.request.body).toEqual({
      courseBaseId: 'b1',
      startDate: '2030-01-01',
      endDate: '2030-05-01',
      displayName: 'Noche',
      enrollmentStartDate: null,
      enrollmentDeadline: null,
      maxStudents: 30,
      professors: [{ accountId: 'a1', role: 'PROFESSOR' }],
    });
    call.flush(cohort);

    expect(status).toBe(201);
  });

  it('tells the screens why a cohort cannot be archived', () => {
    const problem = failure(http.post('/api/course/course-cohorts/c1/archive', {}));

    backend
      .expectOne(`${COHORTS}/c1/archive`)
      .flush(
        { type: 'urn:aulaquest:problem:cohort-archive-blocked', reason: 'MISSING_FINAL_STATUS' },
        { status: 409, statusText: 'Conflict' },
      );

    expect(problem()['code']).toBe('MISSING_FINAL_ACADEMIC_STATUS');
  });

  it('sends only what changed in the settings: the monolith keeps what is not there', () => {
    let answer: unknown;
    http
      .patch('/api/course/course-cohorts/c1', { settings: { maxStudents: 40 } })
      .subscribe(value => (answer = value));

    const call = backend.expectOne(`${COHORTS}/c1`);
    expect(call.request.method).toBe('PATCH');
    expect(JSON.parse(JSON.stringify(call.request.body))).toEqual({ maxStudents: 40 });
    call.flush(cohort);

    expect(answer).toEqual(
      expect.objectContaining({ courseBaseName: 'Algebra', professorRole: 'GESTOR' }),
    );
  });
});
