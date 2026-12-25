import { describe, expect, it, beforeEach, afterEach } from 'vitest';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { adapterInterceptor } from '../monolith.interceptor';
import { COURSE_ROUTES } from './courses.adapter';

const cohort = (id: string, name: string, myRole: string | null) => ({
  id,
  courseBase: { id: 'b1', name },
  displayName: null,
  status: 'ACTIVE',
  startDate: '2030-01-01',
  endDate: '2030-05-01',
  enrollmentStartDate: null,
  enrollmentDeadline: null,
  maxStudents: 30,
  invitationCode: null,
  myRole,
});

describe('courses adapter', () => {
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(COURSE_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  const page = (...items: unknown[]) => ({ items, page: 0, size: 100, totalItems: items.length });

  it('lists my cohorts in the old page shape, with my role only when I teach', () => {
    let answer: unknown;
    http
      .get('/api/course/course-cohorts/me?page=0&size=12&status=ACTIVE')
      .subscribe(v => (answer = v));

    const call = backend.expectOne(r => r.url === '/api/v1/courses/cohorts');
    expect([call.request.params.get('status'), call.request.params.get('size')]).toEqual([
      'ACTIVE',
      '12',
    ]);
    call.flush(page(cohort('c1', 'Algebra', 'PROFESSOR'), cohort('c2', 'Fisica', 'STUDENT')));

    const content = (answer as { content: Record<string, unknown>[] }).content;
    expect(content[0]).toEqual(
      expect.objectContaining({
        courseBaseName: 'Algebra',
        professorRole: 'PROFESSOR',
        settings: { maxStudents: 30 },
      }),
    );
    expect(content[1]['professorRole']).toBeUndefined();
  });

  it('searches the cohorts here, which the monolith does not', () => {
    let answer: unknown;
    http
      .get('/api/course/course-cohorts/me?page=0&size=10&search=fis')
      .subscribe(v => (answer = v));

    backend
      .expectOne(r => r.url === '/api/v1/courses/cohorts')
      .flush(page(cohort('c1', 'Algebra', null), cohort('c2', 'Fisica', null)));

    expect(answer).toEqual(
      expect.objectContaining({
        totalElements: 1,
        content: [expect.objectContaining({ id: 'c2' })],
      }),
    );
  });

  it('lets only who writes in the cohort change it', () => {
    let answer: unknown;
    http.get('/api/course/course-cohorts/c1/membership').subscribe(v => (answer = v));

    backend
      .expectOne('/api/v1/courses/cohorts/c1')
      .flush(cohort('c1', 'Algebra', 'PROFESSOR_READ_ONLY'));

    expect(answer).toEqual(
      expect.objectContaining({ role: 'PROFESSOR_READ_ONLY', canRead: true, canWrite: false }),
    );
  });
});
