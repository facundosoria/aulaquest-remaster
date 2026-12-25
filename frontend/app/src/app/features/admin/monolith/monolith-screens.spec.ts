import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';

import { provideSpanishI18n } from '../../../core/i18n/i18n-testing';
import { MonolithAccountsPage } from './accounts.page';

describe('screens of the monolith Backoffice', () => {
  it('does not keep the password nor the mail after a deactivation', () => {
    TestBed.configureTestingModule({
      imports: [MonolithAccountsPage],
      providers: [provideHttpClient(), provideHttpClientTesting(), provideSpanishI18n()],
    });
    const http = TestBed.inject(HttpTestingController);
    const page = TestBed.createComponent(MonolithAccountsPage).componentInstance as unknown as {
      deactivating: { set(account: object): void };
      password: { (): string; set(value: string): void };
      typedEmail: { (): string; set(value: string): void };
      deactivate(event: Event): void;
    };
    page.deactivating.set({ id: 'x', email: 'x@demo.test' });
    page.password.set('una-clave');
    page.typedEmail.set('x@demo.test');

    page.deactivate(new Event('submit'));
    http.expectOne(call => call.url.endsWith('/x/deactivation')).flush(null);

    expect(page.password()).toBe('');
    expect(page.typedEmail()).toBe('');
  });
});
