import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';

import { provideI18n } from '../../../core/i18n/provide-i18n';
import { MonolithGradesPageComponent } from './monolith-grades-page.component';

describe('MonolithGradesPageComponent', () => {
  it('takes a grade to the teacher view of that delivery', () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        provideI18n(),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { pathFromRoot: [{ params: { cohortId: 'c1' } }] } },
        },
      ],
    });
    const fixture = TestBed.createComponent(MonolithGradesPageComponent);
    TestBed.inject(HttpTestingController)
      .expectOne(r => r.url === '/api/v1/challenges/cohorts/c1/grades')
      .flush({
        challenges: [{ id: 'ch1', title: 'T' }],
        students: {
          items: [
            {
              accountId: 's1',
              firstNames: 'Ana',
              lastNames: 'Paz',
              finalGradeStatus: 'PASSED',
              cells: [{ challengeId: 'ch1', attemptId: 'a1', countedScore: 95, status: 'PASSED' }],
            },
          ],
          page: 0,
          size: 50,
          totalItems: 1,
        },
      });
    fixture.detectChanges();

    const link = (fixture.nativeElement as HTMLElement).querySelector('td a');

    expect(link?.getAttribute('href')).toBe(
      '/challenges/theoretical/teacher/attempts/a1?cohortId=c1&challengeId=ch1&studentId=s1',
    );
  });
});
