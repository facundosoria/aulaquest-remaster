import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';

import { NotificationsService } from '../../features/notifications/data-access/services/notifications.service';
import { provideFakeI18n } from '../i18n/i18n-testing';
import { resetSessionState } from './session-reset';

describe('notifications across accounts', () => {
  it('forgets the unread count and ignores the answer asked by the previous account', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideFakeI18n()],
    });
    const notifications = TestBed.inject(NotificationsService);
    const server = TestBed.inject(HttpTestingController);
    notifications.fetchUnreadCount();
    server.expectOne(r => r.url.endsWith('/unread-count')).flush({ count: 4 });
    notifications.fetchUnreadCount();
    const late = server.expectOne(r => r.url.endsWith('/unread-count'));

    resetSessionState();
    late.flush({ count: 4 });

    expect(notifications.unreadCount()).toBe(0);
  });

  it('does not put back what the previous account saw when marking as read fails', () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideFakeI18n()],
    });
    const notifications = TestBed.inject(NotificationsService);
    const server = TestBed.inject(HttpTestingController);
    notifications.fetchUnreadCount();
    server.expectOne(r => r.url.endsWith('/unread-count')).flush({ count: 4 });
    notifications.markAsRead('n1');
    notifications.markAllAsRead();
    const one = server.expectOne(r => r.url.endsWith('/n1/read'));
    const all = server.expectOne(r => r.url.endsWith('/read-all'));

    resetSessionState();
    one.flush(null, { status: 500, statusText: 'Server Error' });
    expect(notifications.unreadCount()).toBe(0);
    all.flush(null, { status: 500, statusText: 'Server Error' });
    expect(notifications.unreadCount()).toBe(0);
  });
});
