import { HttpErrorResponse, HttpResponse } from '@angular/common/http';
import { Observable, catchError, map, of, throwError } from 'rxjs';

import type { MeResponse, Role } from '../../models/auth.model';
import type { AdapterRoute, Monolith } from '../adapter';
import { frontPermissions } from './permissions';

/** `SessionResponse` of the monolith: login, 2FA and `/me`. */
export interface Session {
  account: {
    id: string;
    email: string;
    firstNames: string;
    lastNames: string;
    role: Role;
    status: string;
    mustChangePassword: boolean;
  };
  organization: { id: string; slug: string; name: string };
  permissions: string[];
  accessExpiresAt: string;
  terms?: { version: number; requiredFrom: string; blocking: boolean };
}

/** The public auth commands get the slug from `authOrganizationInterceptor`, under either casing. */
const AUTH = '/api/users/public/auth';

/** The shape the monolith requires of a slug (`Organization.SLUG`). */
const SLUG = /^[a-z0-9][a-z0-9-]{2,39}$/;

/** Without a `Date`: half the access life of the monolith (10 minutes). */
const UNKNOWN_EXPIRY_SECONDS = 300;
/** The front renews 60 s before the end: a shorter answer would make it renew without pause. */
const LEAST_EXPIRY_SECONDS = 90;

/**
 * Seconds left of the access, measured with the server's clock (the `Date` header): the clock of the
 * computer may be hours off. The timer then counts that duration.
 */
function expiresIn(accessExpiresAt: string, response: HttpResponse<unknown>): number {
  const left = Math.round(
    (Date.parse(accessExpiresAt) - Date.parse(response.headers.get('Date') ?? '')) / 1000,
  );
  return Number.isFinite(left) ? Math.max(LEAST_EXPIRY_SECONDS, left) : UNKNOWN_EXPIRY_SECONDS;
}

const sessionOf = (response: HttpResponse<unknown>) => {
  const session = response.body as Session;
  return {
    expiresIn: expiresIn(session.accessExpiresAt, response),
    organizationId: session.organization.id,
    organizationSlug: session.organization.slug,
  };
};

function meOf({ account, organization, terms }: Session): MeResponse {
  return {
    id: account.id,
    email: account.email,
    firstNames: account.firstNames,
    lastNames: account.lastNames,
    role: account.role,
    organizationId: organization.id,
    organizationSlug: organization.slug,
    organizationName: organization.name,
    accountStatus: account.status,
    mustChangePassword: account.mustChangePassword,
    // The monolith has no first-login steps, guided tour, git link nor secondary e-mail.
    firstLogin: false,
    guidedTourCompleted: true,
    gitLinkRequired: false,
    emailVerified: true,
    termsReacceptanceRequired: terms?.blocking ?? false,
    // Pending but still within the grace period: the account menu offers to accept them.
    newerTermsAvailable: !!terms && !terms.blocking,
    currentTermsEnforcementDate: terms?.requiredFrom ?? null,
  };
}

const session = (monolith: Monolith): Observable<Session> =>
  monolith.get<Session>('/api/v1/auth/me');

/** An organization that does not exist (404) is told like a wrong password. */
function asWrongPassword(error: unknown): Observable<never> {
  if (!(error instanceof HttpErrorResponse) || error.status !== 404) return throwError(() => error);
  return throwError(
    () =>
      new HttpErrorResponse({
        status: 401,
        url: error.url ?? undefined,
        error: { type: 'https://tpi.utn.frc/errors/invalid-credentials', status: 401 },
      }),
  );
}

/** 200 is a session; 202 asks for the code that was mailed. */
function signIn(response: HttpResponse<unknown>): unknown {
  if (response.status !== 202) return sessionOf(response);
  const challenge = response.body as { challengeId: string; maskedEmail: string };
  return {
    challengeId: challenge.challengeId,
    maskedEmail: challenge.maskedEmail,
    message: '',
    channel: 'INSTITUTIONAL',
    alternateAvailable: false,
  };
}

export const AUTH_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'POST',
    path: `${AUTH}/login`,
    handle: ({ body }, monolith) =>
      monolith
        .send('POST', '/api/v1/auth/login', {
          body: {
            organization: body['organizationSlug'],
            email: body['email'],
            password: body['password'],
          },
        })
        .pipe(map(signIn), catchError(asWrongPassword)),
  },
  {
    method: 'POST',
    path: `${AUTH}/2fa/verify`,
    handle: ({ body }, monolith) =>
      monolith
        .send('POST', '/api/v1/auth/2fa/verify', {
          body: { challengeId: body['challengeId'], code: body['code'] },
        })
        .pipe(map(sessionOf)),
  },
  {
    method: 'POST',
    path: `${AUTH}/refresh`,
    handle: (_request, monolith) =>
      monolith.send<{ accessExpiresAt: string }>('POST', '/api/v1/auth/refresh').pipe(
        map(response => ({
          expiresIn: expiresIn(response.body!.accessExpiresAt, response),
        })),
      ),
  },
  {
    method: 'POST',
    path: '/api/users/auth/logout',
    handle: (_request, monolith) => monolith.post('/api/v1/auth/logout'),
  },
  {
    method: 'GET',
    path: '/api/users/me',
    handle: (_request, monolith) => session(monolith).pipe(map(meOf)),
  },
  {
    method: 'GET',
    path: '/api/users/me/capabilities',
    handle: (_request, monolith) =>
      session(monolith).pipe(
        map(({ account, organization, permissions }) => ({
          userId: account.id,
          organizationId: organization.id,
          version: 1,
          permissions: frontPermissions(permissions),
        })),
      ),
  },
  {
    // The monolith publishes nothing about an organization before the sign-in: a well formed slug
    // is taken as good and shown as the name until the session brings the real one. One that does
    // not exist fails at the sign-in like a wrong password.
    method: 'GET',
    path: '/api/users/public/organizations/:slug',
    handle: ({ path: { slug }, original }) =>
      SLUG.test(slug)
        ? of({
            slug,
            name: slug,
            logoUrl: null,
            primaryColor: null,
            accessMethods: ['PASSWORD'],
            selfRegistration: false,
          })
        : throwError(() => new HttpErrorResponse({ status: 404, url: original.url })),
  },
];
