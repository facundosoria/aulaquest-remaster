import { describe, expect, it, beforeEach, afterEach } from 'vitest';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { adapterInterceptor } from '../monolith.interceptor';
import { SECTION_ROUTES } from './sections.adapter';
import { resetSessionState } from '../../auth/session-reset';

const API = '/api/v1/courses';

const file = {
  id: 'f1',
  kind: 'FILE',
  title: 'Apunte',
  description: null,
  url: null,
  fileName: 'apunte.txt',
  mediaType: 'text/plain',
  size: 4,
  version: 0,
};

const section = {
  id: 's1',
  title: 'Unidad 1',
  description: null,
  visible: false,
  version: 3,
  contents: [file],
};

describe('sections adapter', () => {
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(SECTION_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('creates a section and shows it with a second call: the monolith creates it hidden', () => {
    let answer: unknown;
    http
      .post('/api/course/course-cohorts/c1/sections', { title: 'Unidad 1', isVisible: true })
      .subscribe(value => (answer = value));

    backend.expectOne(`${API}/cohorts/c1/sections`).flush(section);
    const show = backend.expectOne(`${API}/sections/s1`);
    expect(show.request.body).toEqual(expect.objectContaining({ visible: true, version: 3 }));
    show.flush({ ...section, visible: true });

    expect(answer).toEqual(
      expect.objectContaining({ courseCohortId: 'c1', description: '', isVisible: true }),
    );
  });

  it('changes one field of a section sending the rest as it was last read', () => {
    http.put('/api/course/course-sections/s1', { title: 'Unidad I' }).subscribe();

    backend.expectOne(`${API}/sections/s1`).flush(section);
    const save = backend.expectOne(r => r.method === 'PUT');
    expect(save.request.body).toEqual({
      title: 'Unidad I',
      description: null,
      visible: false,
      version: 3,
    });
    save.flush(section);
  });

  it('uploads a file as raw bytes, whatever the file says it is: anything else is a 415', () => {
    let answer: unknown;
    http
      .post(
        '/api/course/course-sections/s1/files?title=Apunte',
        new File(['hola'], 'apunte.txt', { type: 'text/plain' }),
      )
      .subscribe(value => (answer = value));

    const upload = backend.expectOne(r => r.url === `${API}/sections/s1/files`);
    expect((upload.request.body as Blob).type).toBe('application/octet-stream');
    expect(upload.request.params.get('name')).toBe('apunte.txt');
    expect(upload.request.params.get('title')).toBe('Apunte');
    upload.flush(file);
    backend.expectOne(`${API}/sections/s1`).flush(section);

    expect(answer).toEqual(
      expect.objectContaining({ type: 'FILE', fileName: 'apunte.txt', status: 'READY' }),
    );
  });

  it('does not fill an edit with what the previous account read', () => {
    http.get('/api/course/course-cohorts/c1/sections').subscribe();
    backend.expectOne(`${API}/cohorts/c1/sections`).flush([section]);
    resetSessionState();

    http.patch('/api/course/course-contents/f1', { title: 'Otro' }).subscribe();

    const sent = backend.expectOne(`${API}/contents/f1`);
    expect(sent.request.body).toEqual({ title: 'Otro', description: '' });
    sent.flush(file);
  });
});
