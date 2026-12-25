import { describe, expect, it } from 'vitest';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { TokenStoreService } from '../../services/token-store.service';
import { adapterInterceptor } from '../monolith.interceptor';
import { ROSTER_ROUTES } from './roster.adapter';

describe('roster adapter for a student', () => {
  it('asks only for the teachers: the other lists belong to the staff', () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(ROSTER_ROUTES)])),
        provideHttpClientTesting(),
        { provide: TokenStoreService, useValue: { roles: () => ['STUDENT'] } },
      ],
    });
    const backend = TestBed.inject(HttpTestingController);
    let names: unknown;

    TestBed.inject(HttpClient)
      .get<{ content: { fullName: string }[] }>('/api/course/course-cohorts/c1/participants')
      .subscribe(found => (names = found.content.map(p => p.fullName)));

    backend
      .expectOne('/api/v1/courses/cohorts/c1/professors')
      .flush([{ accountId: 'p1', firstNames: 'Ada', lastNames: 'Sol', role: 'PROFESSOR_EDIT' }]);
    backend.verify();
    expect(names).toEqual(['Ada Sol']);
  });
});
