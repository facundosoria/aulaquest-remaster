import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { adapterInterceptor } from '../monolith.interceptor';
import { GRADE_BREAKDOWN_ROUTES } from './grade-breakdown.adapter';

describe('own grade breakdown', () => {
  it('tells the attempts used from the own grade of the monolith', () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(GRADE_BREAKDOWN_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
    let answer: { studentId: string; challenges: Record<string, unknown>[] } | undefined;
    TestBed.inject(HttpClient)
      .get<NonNullable<typeof answer>>(
        '/api/engine-challenge/courses/c1/students/me/grade/breakdown',
      )
      .subscribe(value => (answer = value));

    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/challenges/cohorts/c1/grades/me')
      .flush({
        accountId: 'a1',
        finalScore: null,
        finalGradeStatus: 'IN_PROGRESS',
        cells: [{ challengeId: 'd1', status: 'PASSED', attempts: 2 }],
      });

    expect(answer?.studentId).toBe('a1');
    const [cell] = answer?.challenges ?? [];
    expect([cell['challengeId'], cell['status'], cell['attemptsUsed']]).toEqual([
      'd1',
      'COMPLETED',
      2,
    ]);
  });
});
