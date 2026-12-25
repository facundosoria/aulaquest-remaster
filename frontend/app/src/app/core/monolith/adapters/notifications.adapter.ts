import { map, of } from 'rxjs';

import type { AdapterRoute } from '../adapter';

/** `NotificationResponse` of the monolith. */
export interface Notice {
  id: string;
  kind: string;
  category: 'CHALLENGES' | 'COINS' | 'COMMUNITY' | 'ACCOUNT';
  title: string;
  body: string;
  link: string | null;
  createdAt: string;
  readAt: string | null;
}

/** The front groups coins under Mercado. */
const CATEGORY = {
  CHALLENGES: 'CHALLENGES',
  COINS: 'MARKET',
  COMMUNITY: 'COMMUNITY',
  // Shown under the System filter.
  ACCOUNT: 'ACCOUNT',
} as const;

/** The monolith points at routes the front names differently. */
export function frontLink(link: string | null): string | null {
  if (!link) return null;
  return link
    .replace(/^\/terms$/, '/accept-terms')
    .replace(/^\/accounting\/([^/?]+)$/, '/accounting?course=$1')
    .replace(/^(\/courses\/[^/]+\/challenges\/[^/?]+)$/, '$1/intro');
}

export const noticeOf = (notice: Notice) => ({
  id: notice.id,
  userId: '',
  title: notice.title,
  body: notice.body,
  isRead: notice.readAt !== null,
  createdAt: notice.createdAt,
  targetUrl: frontLink(notice.link),
  notificationType: notice.kind,
  category: CATEGORY[notice.category],
  // The monolith already writes the text: the dictionaries of the old types do not apply.
  textSource: 'CUSTOM' as const,
});

export const NOTIFICATION_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: '/api/notifications',
    handle: ({ query }, monolith) => {
      const size = Math.min(Number(query.get('size') ?? 20), 100);
      return monolith
        .get<{ items: Notice[]; page: number; size: number; totalItems: number }>(
          '/api/v1/notifications',
          { page: query.get('page') ?? 0, size, unreadOnly: query.get('unreadOnly') ?? false },
        )
        .pipe(
          map(({ items, page, totalItems }) => ({
            items: items.map(noticeOf),
            page,
            size,
            total: totalItems,
            totalPages: Math.ceil(totalItems / size),
            hasNext: (page + 1) * size < totalItems,
          })),
        );
    },
  },
  {
    method: 'GET',
    path: '/api/notifications/unread-count',
    handle: (_request, monolith) => monolith.get('/api/v1/notifications/unread-count'),
  },
  {
    // The monolith has no category catalog: no category filters.
    method: 'GET',
    path: '/api/notifications/categories',
    handle: () => of({ categories: [] }),
  },
  {
    method: 'PATCH',
    path: '/api/notifications/:id/read',
    handle: ({ path }, monolith) => monolith.post(`/api/v1/notifications/${path['id']}/read`),
  },
  {
    method: 'POST',
    path: '/api/notifications/read-all',
    handle: (_request, monolith) => monolith.post('/api/v1/notifications/read-all'),
  },
];
