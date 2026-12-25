import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { adapterInterceptor } from '../monolith.interceptor';
import { STUDENT_NAME_ROUTES } from './student-names.adapter';

describe('student names adapter', () => {
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(STUDENT_NAME_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  const ask = (): unknown[] => {
    const answers: unknown[] = [];
    http
      .post('/api/users/profile/mini/by-ids', { userIds: ['a'] })
      .subscribe(rows => answers.push(rows));
    return answers;
  };

  it('takes the names from the grade sheets and stops once it has them all', () => {
    const answers = ask();
    backend.expectOne('/api/v1/auth/me').flush({ permissions: ['challenges.results.read'] });
    backend
      .expectOne(r => r.url === '/api/v1/courses/cohorts')
      .flush({ items: [{ id: 'c1' }, { id: 'c2' }, { id: 'c3' }] });
    backend
      .expectOne(r => r.url === '/api/v1/challenges/cohorts/c1/grades')
      .flush(null, { status: 403, statusText: 'Forbidden' });
    backend
      .expectOne(r => r.url === '/api/v1/challenges/cohorts/c2/grades')
      .flush({
        students: {
          items: [{ accountId: 'a', firstNames: 'Ana', lastNames: 'Paz' }],
          page: 0,
          size: 100,
          totalItems: 1,
        },
      });
    expect(answers).toEqual([[{ id: 'a', found: true, firstNames: 'Ana', lastNames: 'Paz' }]]);
  });

  it('reads no grade sheet for someone who cannot see results', () => {
    const answers = ask();
    backend.expectOne('/api/v1/auth/me').flush({ permissions: [] });
    expect(answers).toEqual([[{ id: 'a', found: false, firstNames: null, lastNames: null }]]);
  });
});
