import { HttpErrorResponse } from '@angular/common/http';

const PREFIX = 'urn:aulaquest:problem:';

/** Monolith codes that the screens know by another name. The rest keep theirs. */
const RENAMED: Readonly<Record<string, string>> = {
  unauthenticated: 'not-authenticated',
  forbidden: 'access-denied',
  'validation-error': 'validation',
  'not-found': 'resource-not-found',
  'account-pending-activation': 'pending-account',
  'terms-not-accepted': 'terms-pending',
  'no-lives-left': 'accounting-reservation-rejected',
};

const isRecord = (value: unknown): value is Record<string, unknown> =>
  typeof value === 'object' && value !== null && !Array.isArray(value);

/**
 * Turns a `ProblemDetail` of the monolith into the shape the front reads: the type URI whose last
 * segment is the slug, `errors` as a list and `params`. Anything else is returned untouched.
 */
export function toFrontProblem(error: unknown): unknown {
  if (!(error instanceof HttpErrorResponse) || !isRecord(error.error)) return error;
  const body = error.error;
  const type = body['type'];
  if (typeof type !== 'string' || !type.startsWith(PREFIX)) return error;
  const code = type.slice(PREFIX.length);
  const errors = body['errors'];
  const retryAfterSeconds = body['retryAfterSeconds'];
  return new HttpErrorResponse({
    status: error.status,
    statusText: error.statusText,
    headers: error.headers,
    url: error.url ?? undefined,
    error: {
      ...body,
      type: `https://tpi.utn.frc/errors/${RENAMED[code] ?? code}`,
      // The screens tell a lack of lives from another rejected reservation by its reason.
      ...(code === 'no-lives-left' ? { reason: 'INSUFFICIENT_LIVES' } : {}),
      errors: isRecord(errors)
        ? Object.entries(errors).map(([field, message]) => ({
            field,
            code: 'VALIDATION_INVALID',
            params: {},
            message: String(message),
          }))
        : [],
      ...(retryAfterSeconds === undefined ? {} : { params: { retryAfterSeconds } }),
    },
  });
}
