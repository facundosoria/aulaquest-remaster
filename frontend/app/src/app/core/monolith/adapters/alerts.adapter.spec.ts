import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';

import { adapterInterceptor } from '../monolith.interceptor';
import { ALERT_ROUTES } from './alerts.adapter';

describe('alerts adapter', () => {
  it('reads the filters from the address and calls a cohort a course', () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(ALERT_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
    const server = TestBed.inject(HttpTestingController);
    let found: unknown;
    TestBed.inject(HttpClient)
      .get('/api/backoffice/reports/alerts/page?page=0&size=6&status=ACTIVE&courseId=c1')
      .subscribe(body => (found = body));

    const call = server.expectOne(c => c.url === '/api/v1/reporting/alerts');
    expect(call.request.params.get('cohortId')).toBe('c1');
    expect(call.request.params.get('status')).toBe('ACTIVE');
    call.flush({ items: [{ id: 'a1', cohortId: 'c1' }], page: 0, size: 6, totalItems: 1 });

    expect(found).toEqual({
      content: [{ id: 'a1', courseId: 'c1' }],
      page: 0,
      size: 6,
      totalElements: 1,
    });
  });
});
