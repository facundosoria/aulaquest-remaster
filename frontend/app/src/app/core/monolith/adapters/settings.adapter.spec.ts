import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { adapterInterceptor } from '../monolith.interceptor';
import { SETTING_ROUTES } from './settings.adapter';

describe('monolith settings adapter', () => {
  it('translates the keys of an object value in both directions', () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(SETTING_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
    const backend = TestBed.inject(HttpTestingController);
    let saved: unknown;
    TestBed.inject(HttpClient)
      .put('/api/backoffice/system-settings/SYS-05', { value: { minDays: 7 } })
      .subscribe(setting => (saved = setting));

    const call = backend.expectOne('/api/v1/administration/settings/SYS-05');
    expect(call.request.body).toEqual({ value: { min_days: 7 } });
    call.flush({ key: 'SYS-05', value: { min_days: 7 }, version: 2 });

    expect(saved).toEqual({ key: 'SYS-05', value: { minDays: 7 }, version: 2 });
    backend.verify();
  });
});
