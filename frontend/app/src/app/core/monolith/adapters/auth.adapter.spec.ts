import {
  HttpClient,
  HttpErrorResponse,
  provideHttpClient,
  withInterceptors,
} from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { adapterInterceptor } from '../monolith.interceptor';
import { AUTH_ROUTES } from './auth.adapter';

describe('auth adapter: how long the access lasts', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(AUTH_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
  });

  afterEach(() => vi.useRealTimers());

  function renew(headers: Record<string, string>, accessExpiresAt: string): unknown {
    let answer: unknown;
    TestBed.inject(HttpClient)
      .post('/api/users/public/auth/refresh', {})
      .subscribe(body => (answer = body));
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/auth/refresh')
      .flush({ accessExpiresAt }, { headers });
    return answer;
  }

  const server = { Date: 'Fri, 25 Dec 2026 10:00:00 GMT' };

  it.each(['2026-12-25T07:00:00Z', '2026-12-25T13:00:00Z'])(
    'comes from the server clock, not from a computer that says %s',
    computer => {
      vi.useFakeTimers();
      vi.setSystemTime(new Date(computer));

      expect(renew(server, '2026-12-25T10:10:00Z')).toEqual({ expiresIn: 600 });
    },
  );

  it('is never so short that the front renews without pause', () => {
    expect(renew(server, '2026-12-25T10:00:05Z')).toEqual({ expiresIn: 90 });
  });

  it('is a prudent value when the answer brings no date', () => {
    expect(renew({}, '2026-12-25T10:10:00Z')).toEqual({ expiresIn: 300 });
  });
});

describe('auth adapter: signing in', () => {
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(AUTH_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('signs in with the organization and answers the old session shape', () => {
    let answer: unknown;
    http
      .post('/api/users/public/auth/login', {
        organization_slug: 'demo',
        email: 'a@demo.test',
        password: 'x',
      })
      .subscribe(value => (answer = value));

    const call = backend.expectOne('/api/v1/auth/login');
    expect(call.request.body).toEqual({
      organization: 'demo',
      email: 'a@demo.test',
      password: 'x',
    });
    call.flush({
      organization: { id: 'o1', slug: 'demo', name: 'Demo' },
      accessExpiresAt: new Date(Date.now() + 600_000).toISOString(),
    });

    const { organizationSlug, organizationId } = answer as Record<string, string>;
    expect([organizationSlug, organizationId]).toEqual(['demo', 'o1']);
  });

  it('tells an organization that does not exist like a wrong password', () => {
    let status: number | undefined;
    http
      .post('/api/users/public/auth/login', { organization_slug: 'nadie' })
      .subscribe({ error: (error: HttpErrorResponse) => (status = error.status) });

    backend
      .expectOne('/api/v1/auth/login')
      .flush(
        { type: 'urn:aulaquest:problem:not-found', status: 404 },
        { status: 404, statusText: 'Not Found' },
      );

    expect(status).toBe(401);
  });

  it('turns a problem of the monolith into the slug the screens know', () => {
    let problem: { type?: string } | undefined;
    http.get('/api/users/me').subscribe({
      error: (error: HttpErrorResponse) => (problem = error.error as { type: string }),
    });

    backend
      .expectOne('/api/v1/auth/me')
      .flush(
        { type: 'urn:aulaquest:problem:unauthenticated', status: 401 },
        { status: 401, statusText: 'Unauthorized' },
      );

    expect(problem?.type).toBe('https://tpi.utn.frc/errors/not-authenticated');
  });
});
