import { map, of, switchMap } from 'rxjs';

import type { AdapterRoute } from '../adapter';
import type { Session } from './auth.adapter';

/** `TermsResponse` of the monolith: only `version` when there is no published text. */
interface Terms {
  version: number | null;
  content?: string;
  summary?: string | null;
  publishedAt?: string;
  requiredFrom?: string;
}

interface Acceptances {
  items: { version: number; acceptedAt: string }[];
}

const ME_TERMS = '/api/users/me/terms';

/** The old screens show one text per role; the monolith has a single one for everybody. */
function documentOf(terms: Terms) {
  const content = terms.content ?? '';
  return {
    versionCode: terms.version === null ? '' : String(terms.version),
    effectiveFrom: terms.publishedAt ?? '',
    enforcementDate: terms.requiredFrom ?? null,
    changeSummary: terms.summary ?? '',
    sections: { STUDENT: content, PROFESSOR: content, GESTOR: content, ADMIN: content },
    upcoming: null,
  };
}

/** The acceptance screen of a signed-in person. */
export const TERMS_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: '/api/users/public/legal/terms',
    handle: (_request, monolith) =>
      monolith.get<Session>('/api/v1/auth/me').pipe(
        switchMap(session =>
          monolith.get<Terms>('/api/v1/auth/terms', { organization: session.organization.slug }),
        ),
        map(documentOf),
      ),
  },
  {
    method: 'GET',
    path: `${ME_TERMS}/history`,
    handle: (_request, monolith) =>
      monolith.get<Acceptances>('/api/v1/auth/terms/acceptances', { size: 100 }).pipe(
        map(({ items }) => ({
          content: items.map(item => ({
            eventType: 'ACCEPTED',
            versionCode: String(item.version),
            occurredAt: item.acceptedAt,
          })),
          page: 0,
          size: items.length,
          totalElements: items.length,
          totalPages: 1,
        })),
      ),
  },
  {
    method: 'POST',
    path: `${ME_TERMS}/accept`,
    handle: ({ body }, monolith) =>
      monolith.post('/api/v1/auth/terms/acceptances', { version: Number(body['termsVersion']) }),
  },
  {
    // The monolith keeps no trace of a refusal: the screen just signs the person out.
    method: 'POST',
    path: `${ME_TERMS}/reject`,
    handle: () => of(null),
  },
];
