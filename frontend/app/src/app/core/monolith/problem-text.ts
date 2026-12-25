import type { I18nPort } from '../i18n';
import { ApiError } from '../models/problem-details.model';

/** What a screen of the monolith shows for a failed request: its field errors, else its detail. */
export function problemText(error: unknown, i18n: Pick<I18nPort, 't'>): string {
  if (!(error instanceof ApiError)) {
    return i18n.t('common.monolithFailed');
  }
  const fields = (error.problem.errors ?? []).map(field => field.message).filter(Boolean);
  if (fields.length > 0) return fields.join(' ');
  return error.problem.detail || error.message;
}
