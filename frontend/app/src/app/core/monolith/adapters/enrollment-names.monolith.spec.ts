import { describe, expect, it } from 'vitest';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { adapterInterceptor } from '../monolith.interceptor';
import { ENROLLMENT_ROUTES } from './enrollments.adapter';

const URL = '/api/v1/courses/cohorts/c1/enrollments';

const enrollment = (id: string, person: Record<string, string | null>) => ({
  id,
  cohortId: 'c1',
  accountId: `a-${id}`,
  studentNumber: 'G-2',
  status: 'PENDING',
  type: 'INVITATION_CODE',
  enrolledAt: '2030-01-01T00:00:00Z',
  decisionReason: null,
  finalStatus: null,
  active: true,
  ...person,
});

describe('enrollment rows in the monolith', () => {
  it('names each row from the list itself, and falls back to the student number', () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor([...ENROLLMENT_ROUTES])])),
        provideHttpClientTesting(),
      ],
    });
    const backend = TestBed.inject(HttpTestingController);
    let labels: unknown[] = [];
    TestBed.inject(HttpClient)
      .get<{ content: Record<string, unknown>[] }>('/api/course/course-cohorts/c1/enrollments')
      .subscribe(page => (labels = page.content.map(row => row['institutionalEmail'])));

    const items = [
      enrollment('e1', { firstNames: 'Ana', lastNames: 'Paz', email: 'ana@demo.test' }),
      enrollment('e2', { firstNames: null, lastNames: null, email: null }),
    ];
    backend.expectOne(r => r.url === URL).flush({ items, page: 0, size: 100, totalItems: 2 });
    backend.verify();

    expect(labels).toEqual(['Ana Paz', 'Legajo G-2']);
  });
});
