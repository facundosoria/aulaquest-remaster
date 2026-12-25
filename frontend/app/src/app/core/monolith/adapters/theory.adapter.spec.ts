import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { adapterInterceptor } from '../monolith.interceptor';
import { THEORY_ATTEMPT_ROUTES } from './theory-attempts.adapter';
import { THEORY_BANK_ROUTES } from './theory-bank.adapter';

describe('theoretical adapters', () => {
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(
          withInterceptors([adapterInterceptor([...THEORY_BANK_ROUTES, ...THEORY_ATTEMPT_ROUTES])]),
        ),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('grades an attempt only when every open question has its score', () => {
    const review = {
      questions: [1, 2].map(position => ({
        position,
        type: 'OPEN_ANSWER',
        points: 50,
        answer: { text: 'algo' },
      })),
    };
    const settle = (position: number) =>
      http
        .post(`/api/theoretical-challenge/corrections/att.${position}`, { points: position * 10 })
        .subscribe();
    settle(1);
    backend.expectOne('/api/v1/theoretical/attempts/att/review').flush(review);
    backend.expectNone('/api/v1/theoretical/attempts/att/grading');
    settle(2);
    backend.expectOne('/api/v1/theoretical/attempts/att/review').flush(review);
    const put = backend.expectOne('/api/v1/theoretical/attempts/att/grading');
    expect(
      (put.request.body as { scores: { points: number }[] }).scores.map(s => s.points),
    ).toEqual([10, 20]);
    put.flush({});
  });
});
