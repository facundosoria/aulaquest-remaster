import {
  HttpClient,
  HttpErrorResponse,
  provideHttpClient,
  withInterceptors,
} from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';

import { adapterInterceptor } from '../monolith.interceptor';
import { AUTH_ROUTES } from './auth.adapter';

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
