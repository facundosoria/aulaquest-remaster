import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { adapterInterceptor } from '../monolith.interceptor';
import { TERMS_ROUTES } from './terms.adapter';

describe('terms adapter', () => {
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(TERMS_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('reads the text of the organization of the session as one section per role', () => {
    let answer: unknown;
    http.get('/api/users/public/legal/terms').subscribe(value => (answer = value));
    backend.expectOne('/api/v1/auth/me').flush({ organization: { slug: 'escuela' } });
    backend
      .expectOne('/api/v1/auth/terms?organization=escuela')
      .flush({ version: 2, content: 'Texto de prueba', summary: 'Cambio' });

    const { versionCode, changeSummary, sections } = answer as Record<string, unknown>;
    expect(versionCode).toBe('2');
    expect(changeSummary).toBe('Cambio');
    expect(sections).toEqual({
      STUDENT: 'Texto de prueba',
      PROFESSOR: 'Texto de prueba',
      GESTOR: 'Texto de prueba',
      ADMIN: 'Texto de prueba',
    });
  });

  it('accepts by number', () => {
    http.post('/api/users/me/terms/accept', { termsVersion: '2' }).subscribe();
    const request = backend.expectOne('/api/v1/auth/terms/acceptances');
    expect(request.request.body).toEqual({ version: 2 });
    request.flush(null);
  });
});
