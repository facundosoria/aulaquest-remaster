import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';

import { AuthService } from '../../../../core/auth/auth.service';
import { API } from '../../../../core/config/api.config';
import { provideSpanishI18n } from '../../../../core/i18n/i18n-testing';
import { TokenStoreService } from '../../../../core/services/token-store.service';
import { AcceptTermsPageComponent } from './accept-terms-page.component';

describe('AcceptTermsPageComponent in the monolith', () => {
  it('keeps "accept" disabled until the text is on the page', async () => {
    TestBed.configureTestingModule({
      imports: [AcceptTermsPageComponent],
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([])),
        provideHttpClientTesting(),
        provideSpanishI18n(),
        { provide: AuthService, useValue: { logout: vi.fn(() => of(undefined)) } },
        {
          provide: TokenStoreService,
          useValue: {
            roles: (): string[] => ['STUDENT'],
            patchClaims: vi.fn(),
            termsReacceptanceRequired: (): boolean => true,
          },
        },
      ],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AcceptTermsPageComponent);
    (fixture.componentInstance as unknown as { monolith: boolean }).monolith = true;
    const host = fixture.nativeElement as HTMLElement;
    const accept = () =>
      [...host.querySelectorAll('button')].find(b => b.textContent?.includes('Aceptar'));
    const settle = async () => {
      await new Promise(resolve => setTimeout(resolve));
      fixture.detectChanges();
    };

    fixture.detectChanges();
    http
      .expectOne(call => call.url === API.terms)
      .flush(null, { status: 500, statusText: 'Error' });
    await settle();
    expect(accept()?.disabled).toBe(true);

    [...host.querySelectorAll('button')].find(b => b.textContent?.includes('Reintentar'))?.click();
    await settle();
    http
      .expectOne(call => call.url === API.terms)
      .flush({ versionCode: '1', changeSummary: '', sections: { STUDENT: 'Texto de prueba' } });
    await settle();
    expect(host.textContent).toContain('Texto de prueba');
    expect(accept()?.disabled).toBe(false);
  });
});
