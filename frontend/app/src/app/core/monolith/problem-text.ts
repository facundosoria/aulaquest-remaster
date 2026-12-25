import { ApiError } from '../models/problem-details.model';

/** What a screen of the monolith shows for a failed request: its field errors, else its detail. */
export function problemText(error: unknown): string {
  if (!(error instanceof ApiError)) {
    return 'No pudimos completar la operación. Intentá de nuevo en unos segundos.';
  }
  const fields = (error.problem.errors ?? []).map(field => field.message).filter(Boolean);
  if (fields.length > 0) return fields.join(' ');
  return error.problem.detail || error.message;
}
