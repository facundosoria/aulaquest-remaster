import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { catchError, defaultIfEmpty, from, map, Observable, of, switchMap, throwError } from 'rxjs';

import { AuthService } from '../auth/auth.service';
import { PART_OF_RENEWAL } from '../interceptors/auth-context.tokens';
import { httpStatusOf } from '../models/problem-details.model';
import { TokenStoreService } from '../services/token-store.service';

/** The one 401 of the monolith that a renewal cures: there was no valid access. */
const EXPIRED = 'urn:aulaquest:problem:unauthenticated';

const AUTH = '/api/v1/auth';

/**
 * The routes that open, renew or end a session, and the public ones. The rest of `/api/v1/auth/`
 * (`me`, the password change, the acceptance of the terms) needs an access like any other route.
 */
const NEVER_RENEWED: ReadonlySet<string> = new Set(
  [
    '/login',
    '/2fa/verify',
    '/2fa/resend',
    '/refresh',
    '/logout',
    '/password/reset',
    '/password/reset/confirm',
    '/activation',
    '/admin-recovery',
    '/registration',
    '/terms',
  ].map(route => AUTH + route),
);

/** How many times the session was renewed here: a late 401 of an older access only repeats. */
@Injectable({ providedIn: 'root' })
class Renewals {
  done = 0;
}

/** The problem type of an answer; a download brings its problem as a Blob. */
function problemType(error: HttpErrorResponse): Observable<unknown> {
  const body: unknown = error.error;
  if (!(body instanceof Blob)) return of((body as { type?: unknown } | null)?.type);
  return from(body.text()).pipe(
    map(text => (JSON.parse(text) as { type?: unknown }).type),
    catchError(() => of(undefined)),
  );
}

/**
 * An access that expired is not the end of the session: the request that got the 401 waits for one
 * renewal (shared with whoever is already renewing) and goes out again, once. Only for the 401
 * `unauthenticated`, which the monolith answers before the request does anything. Its other 401s
 * come after: a wrong current password (`invalid-credentials`, on the password change and on the
 * deactivation of an account) has already counted the attempt, so repeating it would count twice,
 * and `session-closed` cannot be renewed. When the renewal is refused, the 401 goes on and ends the
 * session.
 *
 * A request belongs to the person who sent it: if the account or the organization changed meanwhile,
 * it is neither repeated (it would act as the other one) nor allowed to end the new session.
 */
export const sessionRenewalInterceptor: HttpInterceptorFn = (request, next) => {
  const path = request.url.split('?')[0];
  if (
    !path.startsWith('/api/v1/') ||
    NEVER_RENEWED.has(path) ||
    request.context.get(PART_OF_RENEWAL)
  ) {
    return next(request);
  }
  const auth = inject(AuthService);
  const tokens = inject(TokenStoreService);
  const renewals = inject(Renewals);
  const person = (): string => `${tokens.organizationId() ?? ''}:${tokens.userId() ?? ''}`;
  const sentBy = person();
  const sentAfter = renewals.done;
  // Not a 401: nobody is signed out for a request of someone who already left.
  const overtaken = (): Observable<never> =>
    throwError(
      () => new HttpErrorResponse({ status: 499, statusText: 'Session changed', url: request.url }),
    );

  const renewAndRepeat = (error: HttpErrorResponse) => {
    const renewed =
      renewals.done !== sentAfter
        ? of(true)
        : auth.refresh({ silent: true }).pipe(
            map(() => {
              renewals.done++;
              return true;
            }),
            defaultIfEmpty(false),
            // Refused: the 401 stands. Anything else (no network, 5xx) is told as it is and
            // the session stays.
            catchError((failure: unknown) => {
              if (person() !== sentBy) return overtaken();
              const refused = [401, 403].includes(httpStatusOf(failure) ?? 0);
              return throwError(() => (refused ? error : failure));
            }),
          );
    return renewed.pipe(
      switchMap(ok => {
        if (person() !== sentBy) return overtaken();
        return ok && tokens.isAuthenticated() ? next(request) : throwError(() => error);
      }),
    );
  };

  return next(request).pipe(
    catchError((error: unknown) => {
      if (!(error instanceof HttpErrorResponse) || error.status !== 401) {
        return throwError(() => error);
      }
      if (person() !== sentBy) return overtaken();
      return problemType(error).pipe(
        switchMap(type =>
          type === EXPIRED && tokens.isAuthenticated()
            ? renewAndRepeat(error)
            : throwError(() => error),
        ),
      );
    }),
  );
};
