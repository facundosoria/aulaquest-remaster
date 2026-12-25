import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';

import { adapterInterceptor } from '../monolith.interceptor';
import { PROGRESS_ROUTES } from './progress.adapter';
import { REPORTING_ROUTES } from './reporting.adapter';
import { resetSessionState } from '../../auth/session-reset';

describe('reporting and progress adapters', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let answer: unknown;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(
          withInterceptors([adapterInterceptor([...REPORTING_ROUTES, ...PROGRESS_ROUTES])]),
        ),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('gives the teacher panel the old names', () => {
    http.get('/api/backoffice/reports/courses/c1/teacher').subscribe(v => (answer = v));
    backend.expectOne('/api/v1/reporting/cohorts/c1/panel').flush({
      cohortId: 'c1',
      approvalRate: 25,
      riskDistribution: { RED: 1, YELLOW: 0, GREEN: 0 },
      students: [{ accountId: 'a1', challengesPassed: 1, riskFactors: ['A', 'B'] }],
    });
    expect(answer).toMatchObject({
      courseApprovalRate: 25,
      freshness: null,
      students: [{ studentId: 'a1', passed: 1, riskFactors: 'A,B' }],
    });
  });

  it('reads the level from the roadmap of the student', () => {
    http.get('/api/roadmap/courses/c1/students/me/level').subscribe(v => (answer = v));
    backend.expectOne('/api/v1/roadmap/cohorts/c1/roadmap/me').flush({
      xp: { total: 250 },
      level: { level: 2, xpRequired: 250, nextLevelXp: 600, xpToNextLevel: 350, maxLevel: false },
    });
    expect(answer).toMatchObject({ data: { level: 2, totalXp: 250, currentLevelXp: 250 } });
  });

  it('asks the names of a course again for the next account', () => {
    const name = () =>
      http.get('/api/users/profile/a1/cohorts/c9').subscribe({ error: () => undefined });
    const panel = { students: [{ accountId: 'a1' }] };
    name();
    backend.expectOne('/api/v1/reporting/cohorts/c9/panel').flush(panel);
    name();
    backend.expectNone('/api/v1/reporting/cohorts/c9/panel');

    resetSessionState();
    name();

    backend.expectOne('/api/v1/reporting/cohorts/c9/panel').flush(panel);
  });
});
