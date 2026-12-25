import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';

import { API } from '../config/api.config';
import { signingOutInterceptor } from './signing-out.interceptor';

describe('signing out', () => {
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'login', children: [] }]),
        provideHttpClient(withInterceptors([signingOutInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('cancels what was asked and sends nothing else until the screen is left', async () => {
    http.get('/api/a').subscribe();
    const pending = backend.expectOne('/api/a');

    http.post(API.logout, {}).subscribe();
    expect(pending.cancelled).toBe(true);
    backend.expectOne(API.logout).flush(null);

    http.get('/api/b').subscribe();
    backend.expectNone('/api/b');

    await TestBed.inject(Router).navigateByUrl('/login');
    http.get('/api/c').subscribe();
    backend.expectOne('/api/c').flush(null);
  });
});
