import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { beforeEach, describe, expect, it } from 'vitest';

import { adapterInterceptor } from '../monolith.interceptor';
import { COMMUNITY_ROUTES } from './community.adapter';
import { resetSessionState } from '../../auth/session-reset';

describe('community adapter', () => {
  let http: HttpClient;
  let server: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(COMMUNITY_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    server = TestBed.inject(HttpTestingController);
  });

  const author = { id: 'u1', firstNames: 'Ana', lastNames: 'Prueba' };
  const post = {
    id: 'p1',
    cohortId: 'c1',
    forumId: 'f1',
    title: 'Una pregunta',
    body: 'Texto',
    tags: ['java'],
    author,
    status: 'OPEN',
    hidden: false,
    validated: false,
    acceptedAnswerId: null,
    score: 0,
    myVote: 0,
    answersCount: 1,
    comments: [],
  };
  const answer = {
    id: 'a1',
    postId: 'p1',
    author,
    body: 'Respuesta',
    accepted: false,
    score: 1,
    myVote: 1,
    comments: [],
  };

  function flushThread(accepted: boolean): void {
    server
      .expectOne('/api/v1/community/posts/p1')
      .flush({ ...post, acceptedAnswerId: accepted ? 'a1' : null });
    server
      .expectOne(call => call.url === '/api/v1/community/posts/p1/answers')
      .flush({ items: [{ ...answer, accepted }], page: 0, size: 50, totalItems: 1 });
  }

  it('builds the old thread from the post and its answers', () => {
    let thread: unknown;
    http.get('/api/community/posts/p1').subscribe(body => (thread = body));
    flushThread(false);

    expect(thread).toMatchObject({
      contentMarkdown: 'Texto',
      status: 'ANSWERED',
      author: { userId: 'u1', displayName: 'Ana Prueba' },
      answers: [{ contentMarkdown: 'Respuesta', isAccepted: false, myVote: 1 }],
    });
  });

  it('answers an acceptance with the thread it left', () => {
    http.get('/api/community/posts/p1').subscribe();
    flushThread(false);
    let thread: unknown;
    http.post('/api/community/answers/a1/accept', null).subscribe(body => (thread = body));
    server.expectOne('/api/v1/community/answers/a1/accept').flush({ acceptedAnswerId: 'a1' });
    flushThread(true);

    expect(thread).toMatchObject({ status: 'SOLVED', answers: [{ isAccepted: true }] });
  });

  it('asks the feed with the tabs the monolith knows', () => {
    http.get('/api/community/cohorts/c1/posts?tab=featured&forum_id=f1').subscribe();
    const call = server.expectOne(c => c.url === '/api/v1/community/cohorts/c1/posts');
    // The old parameters travel in the request, not in the address.
    expect(call.request.params.get('tab')).toBe('RECENT');
    call.flush({ items: [], page: 0, size: 20, totalItems: 0 });
  });

  it('hides from a report and resolves it, which the monolith does apart', () => {
    let result: unknown;
    http
      .post('/api/community/posts/p1/moderation', {
        action: 'HIDE',
        reason: 'spam',
        reportId: 'r1',
      })
      .subscribe(body => (result = body));
    const hide = server.expectOne('/api/v1/community/posts/p1/moderation');
    expect(hide.request.body).toEqual({ action: 'HIDE', reason: 'spam' });
    hide.flush({ hidden: true });
    const resolve = server.expectOne('/api/v1/community/reports/r1/resolve');
    expect(resolve.request.body).toEqual({ status: 'RESOLVED', notes: 'spam' });
    resolve.flush({ status: 'RESOLVED' });

    expect(result).toEqual({ hidden: true, reportStatus: 'RESOLVED' });
  });

  it('forgets which post each answer belongs to when the session changes', () => {
    http.get('/api/community/posts/p1').subscribe();
    flushThread(false);
    resetSessionState();

    let failed = false;
    http.post('/api/community/answers/a1/accept', null).subscribe({ error: () => (failed = true) });

    expect(failed).toBe(true);
    server.expectNone('/api/v1/community/answers/a1/accept');
  });
});
