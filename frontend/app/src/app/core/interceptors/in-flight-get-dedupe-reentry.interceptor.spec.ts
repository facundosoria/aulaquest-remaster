import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { describe, expect, it } from 'vitest';

import { inFlightGetDedupeInterceptor } from './in-flight-get-dedupe.interceptor';

describe('inFlightGetDedupeInterceptor, asked again from the answer', () => {
  it('sends a new read instead of joining the one that already answered', () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([inFlightGetDedupeInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    const http = TestBed.inject(HttpClient);
    const controller = TestBed.inject(HttpTestingController);
    let again: unknown;

    http.get('/api/me').subscribe(() => http.get('/api/me').subscribe(value => (again = value)));
    controller.expectOne('/api/me').flush({ id: 1 });
    controller.expectOne('/api/me').flush({ id: 2 });

    expect(again).toEqual({ id: 2 });
    controller.verify();
  });
});
