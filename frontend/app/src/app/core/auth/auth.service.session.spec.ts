import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { API } from '../config/api.config';
import { AuthService } from './auth.service';
import { PART_OF_RENEWAL } from '../interceptors/auth-context.tokens';

describe('AuthService: a renewal answered after signing out', () => {
  let auth: AuthService;
  let http: HttpTestingController;

  beforeEach(() => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    auth = TestBed.inject(AuthService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => vi.useRealTimers());

  it('neither reopens the session nor schedules another renewal', () => {
    auth.refresh({ silent: true }).subscribe();
    const pending = http.expectOne(API.refresh);

    auth.clearLocalSession();
    pending.flush({ expiresIn: 600 });

    http.expectNone(API.me);
    expect(auth.isAuthenticated()).toBe(false);
    vi.advanceTimersByTime(3_600_000);
    http.expectNone(API.refresh);
  });

  it('drops the claims read that was still on its way', () => {
    auth.refresh({ silent: true }).subscribe();
    http.expectOne(API.refresh).flush({ expiresIn: 600 });
    const me = http.expectOne(API.me);

    auth.clearLocalSession();
    me.flush({ id: '1', role: 'STUDENT', firstNames: 'Ana', lastNames: 'Prueba' });

    expect(auth.currentUser()).toBeNull();
    expect(auth.isAuthenticated()).toBe(false);
  });

  it('lets the next person renew while the old request is still unanswered', () => {
    auth.refresh({ silent: true }).subscribe();
    auth.clearLocalSession();
    auth.refresh({ silent: true }).subscribe();

    expect(http.match(API.refresh)).toHaveLength(2);
  });

  it('marks the claims read of a renewal, so it is never made to wait for itself', () => {
    auth.refresh({ silent: true }).subscribe();
    http.expectOne(API.refresh).flush({ expiresIn: 600 });

    expect(http.expectOne(API.me).request.context.get(PART_OF_RENEWAL)).toBe(true);
  });
});
