import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { adapterInterceptor } from '../monolith.interceptor';
import { NOTIFICATION_ROUTES, frontLink } from './notifications.adapter';

describe('notifications adapter', () => {
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(NOTIFICATION_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('answers the history with the old shape', () => {
    let answer: unknown;
    http
      .get('/api/notifications', { params: { page: 0, size: 1, unreadOnly: true } })
      .subscribe(v => (answer = v));

    const call = backend.expectOne(r => r.url === '/api/v1/notifications');
    expect(call.request.params.get('unreadOnly')).toBe('true');
    call.flush({
      items: [
        {
          id: 'n1',
          kind: 'COINS_GRANTED',
          category: 'COINS',
          title: 'Monedas',
          body: 'Recibiste 5',
          link: '/accounting/c1',
          createdAt: '2026-01-01T00:00:00Z',
          readAt: null,
        },
      ],
      page: 0,
      size: 1,
      totalItems: 2,
    });

    expect(answer).toMatchObject({
      total: 2,
      totalPages: 2,
      hasNext: true,
      items: [{ isRead: false, category: 'MARKET', targetUrl: '/accounting?course=c1' }],
    });
  });

  it('marks one read with a POST', () => {
    http.patch('/api/notifications/n1/read', {}).subscribe();
    expect(backend.expectOne('/api/v1/notifications/n1/read').request.method).toBe('POST');
  });

  it('points at routes the front has', () => {
    expect(frontLink('/courses/c1/challenges/d1')).toBe('/courses/c1/challenges/d1/intro');
    expect(frontLink('/attempts/a1/review')).toBe('/attempts/a1/review');
    expect(frontLink('/courses/c1/community/posts/p1')).toBe('/courses/c1/community/posts/p1');
    expect(frontLink(null)).toBeNull();
  });
});
