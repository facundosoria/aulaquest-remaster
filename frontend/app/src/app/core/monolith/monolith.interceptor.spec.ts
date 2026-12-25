import {
  HttpClient,
  HttpErrorResponse,
  HttpParams,
  provideHttpClient,
  withInterceptors,
} from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { of } from 'rxjs';

import type { AdapterRoute } from './adapter';
import { adapterInterceptor, matchRoute } from './monolith.interceptor';

describe('monolith adapter', () => {
  let seen: HttpParams | undefined;
  const routes: readonly AdapterRoute[] = [
    {
      method: 'GET',
      path: '/api/old/:id',
      handle: ({ path }, monolith) => monolith.get(`/api/v1/new/${path['id']}`),
    },
    {
      method: 'GET',
      path: '/api/old',
      handle: ({ query }) => {
        seen = query;
        return of([]);
      },
    },
  ];
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(routes)])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('matches a route by method and whole path', () => {
    expect(matchRoute(routes, 'GET', '/api/old/demo')?.path).toEqual({ id: 'demo' });
    expect(matchRoute(routes, 'GET', '/api/old/demo/more')).toBeNull();
    expect(matchRoute(routes, 'PATCH', '/api/old/demo')).toBeNull();
  });

  it('turns a problem of the monolith into the slug the screens know', () => {
    let problem: { type?: string } | undefined;
    http.get('/api/old/1').subscribe({
      error: (error: HttpErrorResponse) => (problem = error.error as { type: string }),
    });

    backend
      .expectOne('/api/v1/new/1')
      .flush(
        { type: 'urn:aulaquest:problem:unauthenticated', status: 401 },
        { status: 401, statusText: 'Unauthorized' },
      );

    expect(problem?.type).toBe('https://tpi.utn.frc/errors/not-authenticated');
  });

  it('reads what was written in the URL together with the params', () => {
    http
      .get('/api/old?cohortId=c%201&tag=a&q=dos+palabras', { params: { tag: 'b', size: 5 } })
      .subscribe();

    expect(seen?.get('cohortId')).toBe('c 1');
    expect(seen?.get('q')).toBe('dos palabras');
    expect(seen?.getAll('tag')).toEqual(['a', 'b']);
    expect(seen?.get('size')).toBe('5');
  });
});
