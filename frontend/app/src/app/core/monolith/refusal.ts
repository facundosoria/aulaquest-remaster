import { HttpErrorResponse } from '@angular/common/http';

import { ApiError } from '../models/problem-details.model';

/**
 * The sentence the monolith gives for a refusal, for a screen that shows it itself. The session
 * interceptor has usually turned the response into an {@link ApiError} by then.
 */
export function refusalOf(error: unknown): string | null {
  const problem = (
    error instanceof ApiError
      ? error.problem
      : error instanceof HttpErrorResponse
        ? error.error
        : null
  ) as { errors?: { message?: string }[]; detail?: string; title?: string } | null;
  const fields = problem?.errors
    ?.map(e => e.message)
    .filter(Boolean)
    .join(' ');
  // An empty sentence counts as no sentence.
  return [fields, problem?.detail, problem?.title].find(Boolean) ?? null;
}
