import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { OrganizationContextService } from '../../organization/organization-context.service';
import { TokenStoreService } from '../../services/token-store.service';
import { adapterInterceptor } from '../monolith.interceptor';
import { THEORY_ATTEMPT_ROUTES } from './theory-attempts.adapter';
import { resetSessionState } from '../../auth/session-reset';

const question = (position: number) => ({
  position,
  type: 'OPEN_ANSWER',
  statement: 'Explicá',
  points: 10,
  payload: {},
  answer: { text: 'Una respuesta' },
});

describe('theory grading kept until the attempt is complete', () => {
  const userId = signal('teacher-a');

  beforeEach(() => {
    sessionStorage.clear();
    userId.set('teacher-a');
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(THEORY_ATTEMPT_ROUTES)])),
        provideHttpClientTesting(),
        { provide: TokenStoreService, useValue: { userId, organizationId: () => 'o1' } },
        { provide: OrganizationContextService, useValue: { slug: () => 'demo' } },
      ],
    });
  });

  function grade(position: number): HttpTestingController {
    const server = TestBed.inject(HttpTestingController);
    TestBed.inject(HttpClient)
      .post(`/api/theoretical-challenge/corrections/t1.${position}`, { points: 5 })
      .subscribe();
    server
      .expectOne('/api/v1/theoretical/attempts/t1/review')
      .flush({ questions: [question(1), question(2)] });
    return server;
  }

  it('does not hand the scores of one teacher to the next on the same tab', () => {
    grade(1);
    userId.set('teacher-b');

    grade(2).expectNone('/api/v1/theoretical/attempts/t1/grading');
  });

  it('completes the attempt for the teacher who started it', () => {
    grade(1);

    const sent = grade(2).expectOne('/api/v1/theoretical/attempts/t1/grading');
    expect((sent.request.body as { scores: unknown[] }).scores).toHaveLength(2);
  });

  it('does not save under the next account an answer that arrives late', () => {
    const server = TestBed.inject(HttpTestingController);
    TestBed.inject(HttpClient)
      .post('/api/theoretical-challenge/corrections/t1.1', { points: 5 })
      .subscribe();
    userId.set('teacher-b');
    server
      .expectOne('/api/v1/theoretical/attempts/t1/review')
      .flush({ questions: [question(1), question(2)] });

    expect(Object.keys(sessionStorage).filter(key => key.includes('grading'))).toEqual([]);
  });

  it('forgets the challenge titles of the previous account', () => {
    const http = TestBed.inject(HttpClient);
    const server = TestBed.inject(HttpTestingController);
    let titles: unknown;
    const read = () =>
      http.get('/api/engine-challenge/challenges').subscribe(body => (titles = body));
    http.get('/api/theoretical-challenge/corrections/pending?cohortId=c1').subscribe();
    server
      .expectOne(call => call.url === '/api/v1/theoretical/cohorts/c1/gradings')
      .flush({ items: [{ attemptId: 't1', challengeId: 'ch', challengeTitle: 'Parcial' }] });
    read();
    expect(titles).toMatchObject({ totalElements: 1 });

    resetSessionState();
    read();

    expect(titles).toMatchObject({ totalElements: 0 });
  });

  it('reads an attempt again before saving a draft of the next account', () => {
    const http = TestBed.inject(HttpClient);
    const server = TestBed.inject(HttpTestingController);
    const attempt = '/api/v1/challenges/attempts/t9';
    http.get('/api/theoretical-challenge/attempts/t9/student-view').subscribe();
    server.expectOne(attempt).flush({ status: 'OPEN', closedAt: null });
    server.expectOne('/api/v1/theoretical/attempts/t9/questions').flush([]);
    resetSessionState();

    http.put('/api/theoretical-challenge/attempts/t9/draft', { answers: [] }).subscribe();

    server.expectOne(attempt);
  });
});
