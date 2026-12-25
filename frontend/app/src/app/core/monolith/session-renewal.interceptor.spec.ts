import { HttpClient, HttpContext, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Subject } from 'rxjs';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { AuthService } from '../auth/auth.service';
import { PART_OF_RENEWAL } from '../interceptors/auth-context.tokens';
import { TokenStoreService } from '../services/token-store.service';
import { sessionRenewalInterceptor } from './session-renewal.interceptor';

const URL = '/api/v1/courses/cohorts';
const EXPIRED = { status: 401, statusText: 'Unauthorized' };
const problem = (slug: string) => ({ type: `urn:aulaquest:problem:${slug}`, status: 401 });

describe('session renewal', () => {
  let http: HttpClient;
  let server: HttpTestingController;
  let renewal: Subject<unknown>;
  const refresh = vi.fn();
  const userId = signal<string | null>('a');
  const organizationId = signal('o1');

  beforeEach(() => {
    renewal = new Subject();
    userId.set('a');
    organizationId.set('o1');
    refresh.mockReset().mockImplementation(() => renewal);
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([sessionRenewalInterceptor])),
        provideHttpClientTesting(),
        { provide: AuthService, useValue: { refresh } },
        {
          provide: TokenStoreService,
          useValue: { isAuthenticated: () => true, userId, organizationId },
        },
      ],
    });
    http = TestBed.inject(HttpClient);
    server = TestBed.inject(HttpTestingController);
  });

  const renewed = () => {
    renewal.next({});
    renewal.complete();
  };

  it('renews once and repeats the request that was refused', () => {
    let answer: unknown;
    http.post(URL, { name: 'A' }).subscribe(body => (answer = body));
    server.expectOne(URL).flush(problem('unauthenticated'), EXPIRED);
    renewed();
    const again = server.expectOne(URL);
    expect(again.request.body).toEqual({ name: 'A' });
    again.flush({ ok: true });

    expect(answer).toEqual({ ok: true });
    expect(refresh).toHaveBeenCalledTimes(1);
  });

  it('gives up after one repetition, without looping', () => {
    let status = 0;
    http.get(URL).subscribe({ error: (e: { status: number }) => (status = e.status) });
    server.expectOne(URL).flush(problem('unauthenticated'), EXPIRED);
    renewed();
    server.expectOne(URL).flush(problem('unauthenticated'), EXPIRED);

    expect(status).toBe(401);
    expect(refresh).toHaveBeenCalledTimes(1);
    server.verify();
  });

  it('only repeats a late 401 of the access that was already renewed', () => {
    http.get(URL).subscribe();
    http.get(`${URL}/2`).subscribe();
    const late = server.expectOne(`${URL}/2`);
    server.expectOne(URL).flush(problem('unauthenticated'), EXPIRED);
    renewed();
    server.expectOne(URL).flush({});
    late.flush(problem('unauthenticated'), EXPIRED);
    server.expectOne(`${URL}/2`).flush({});

    expect(refresh).toHaveBeenCalledTimes(1);
  });

  it('lets the 401 through when the renewal is refused', () => {
    let status = 0;
    http.get(URL).subscribe({ error: (e: { status: number }) => (status = e.status) });
    server.expectOne(URL).flush(problem('unauthenticated'), EXPIRED);
    renewal.error({ status: 401 });

    expect(status).toBe(401);
    server.verify();
  });

  it('does not end the new session when the renewal of the previous one is refused', () => {
    let status = 0;
    http.get(URL).subscribe({ error: (e: { status: number }) => (status = e.status) });
    server.expectOne(URL).flush(problem('unauthenticated'), EXPIRED);
    userId.set('b');
    renewal.error({ status: 401 });

    expect(status).toBe(499);
    server.verify();
  });

  it('never renews for the routes that open or end a session', () => {
    for (const route of ['login', '2fa/verify', 'refresh', 'logout', 'activation']) {
      http.post(`/api/v1/auth/${route}`, {}).subscribe({ error: () => undefined });
      server.expectOne(`/api/v1/auth/${route}`).flush(problem('unauthenticated'), EXPIRED);
    }

    expect(refresh).not.toHaveBeenCalled();
  });

  it('renews for the read of the own session, which the app repeats every minute', () => {
    http.get('/api/v1/auth/me').subscribe();
    server.expectOne('/api/v1/auth/me').flush(problem('unauthenticated'), EXPIRED);
    renewed();
    server.expectOne('/api/v1/auth/me').flush({});

    expect(refresh).toHaveBeenCalledTimes(1);
  });

  it('does not make the read that ends a renewal wait for that renewal', () => {
    let status = 0;
    http
      .get('/api/v1/auth/me', { context: new HttpContext().set(PART_OF_RENEWAL, true) })
      .subscribe({ error: (e: { status: number }) => (status = e.status) });
    server.expectOne('/api/v1/auth/me').flush(problem('unauthenticated'), EXPIRED);

    expect(status).toBe(401);
    expect(refresh).not.toHaveBeenCalled();
  });

  it('does not repeat a request that already ran: a wrong password counted the attempt', () => {
    let status = 0;
    http
      .post('/api/v1/accounts/x/deactivation', {})
      .subscribe({ error: (e: { status: number }) => (status = e.status) });
    server
      .expectOne('/api/v1/accounts/x/deactivation')
      .flush(problem('invalid-credentials'), EXPIRED);

    expect(status).toBe(401);
    expect(refresh).not.toHaveBeenCalled();
    server.verify();
  });

  it('reads the problem of a download, which comes as a Blob', async () => {
    http.get(URL, { responseType: 'blob' }).subscribe();
    server.expectOne(URL).flush(new Blob([JSON.stringify(problem('unauthenticated'))]), EXPIRED);

    await vi.waitFor(() => expect(refresh).toHaveBeenCalledTimes(1));
  });

  it('never repeats the write of one account with the session of another', () => {
    let status = 0;
    http.post(URL, {}).subscribe({ error: (e: { status: number }) => (status = e.status) });
    server.expectOne(URL).flush(problem('unauthenticated'), EXPIRED);
    userId.set('b');
    renewed();

    server.expectNone(URL);
    expect(status).toBe(499);
  });

  it('does not let a late 401 of a previous session end the new one', () => {
    let status = 0;
    http.get(URL).subscribe({ error: (e: { status: number }) => (status = e.status) });
    const late = server.expectOne(URL);
    userId.set('b');
    late.flush(problem('session-closed'), EXPIRED);

    expect(status).toBe(499);
    expect(refresh).not.toHaveBeenCalled();
  });

  it('counts the same account in another organization as another session', () => {
    http.post(URL, {}).subscribe({ error: () => undefined });
    server.expectOne(URL).flush(problem('unauthenticated'), EXPIRED);
    organizationId.set('o2');
    renewed();

    server.expectNone(URL);
  });
});
