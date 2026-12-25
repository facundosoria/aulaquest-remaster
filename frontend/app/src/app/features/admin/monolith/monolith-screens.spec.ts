import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { describe, expect, it } from 'vitest';

import { provideSpanishI18n } from '../../../core/i18n/i18n-testing';
import { TokenStoreService } from '../../../core/services/token-store.service';
import { MonolithAccountsPage } from './accounts.page';
import { MonolithParametersPage } from './parameters.page';
import { MonolithAdminTermsPage } from './terms.page';

function render<T>(page: Type<T>) {
  TestBed.configureTestingModule({
    imports: [page],
    providers: [
      provideHttpClient(withInterceptors([])),
      provideHttpClientTesting(),
      provideSpanishI18n(),
      {
        provide: TokenStoreService,
        useValue: { roles: (): string[] => ['GESTOR'], userId: (): string => 'me' },
      },
    ],
  });
  const http = TestBed.inject(HttpTestingController);
  const fixture = TestBed.createComponent(page);
  fixture.detectChanges();
  const host = fixture.nativeElement as HTMLElement;
  const settle = async () => {
    await new Promise(resolve => setTimeout(resolve));
    fixture.detectChanges();
  };
  return { http, host, settle };
}

const button = (scope: Element | null, text: string) =>
  [...(scope?.querySelectorAll('button') ?? [])].find(b => b.textContent?.includes(text));

describe('screens of the monolith Backoffice', () => {
  it('offers a manager only what a manager may do to each account', async () => {
    const { http, host, settle } = render(MonolithAccountsPage);
    const account = (id: string, role: string, status: string) => ({
      id,
      email: `${id}@demo.test`,
      firstNames: 'Ana',
      lastNames: 'Prueba',
      role,
      status,
    });
    http
      .expectOne(call => call.url === '/api/v1/accounts')
      .flush({
        items: [
          account('teacher', 'PROFESSOR', 'ACTIVE'),
          account('student', 'STUDENT', 'ACTIVE'),
          account('invited', 'STUDENT', 'PENDING_EMAIL'),
          account('me', 'GESTOR', 'ACTIVE'),
        ],
        totalItems: 4,
      });
    await settle();
    const row = (id: string) => host.querySelector(`[data-email="${id}@demo.test"]`);

    expect(button(row('teacher'), 'Suspender')).toBeDefined();
    expect(row('student')?.querySelectorAll('button').length).toBe(0);
    expect(button(row('invited'), 'Reenviar')).toBeDefined();
    expect(row('me')?.querySelectorAll('button').length).toBe(0);
  });

  it('suspends the account once the dialog confirms it', async () => {
    const { http, host, settle } = render(MonolithAccountsPage);
    http
      .expectOne(call => call.url === '/api/v1/accounts')
      .flush({
        items: [
          {
            id: 'teacher',
            email: 'teacher@demo.test',
            firstNames: 'Ana',
            lastNames: 'Prueba',
            role: 'PROFESSOR',
            status: 'ACTIVE',
          },
        ],
        totalItems: 1,
      });
    await settle();
    button(host.querySelector('.row'), 'Suspender')?.click();
    await settle();
    button(
      document.body.querySelector('[role="alertdialog"], [role="dialog"]'),
      'Suspender',
    )?.click();
    await settle();

    http.expectOne('/api/v1/accounts/teacher/suspension');
  });

  it('does not send a parameter value that is badly written', async () => {
    const { http, host, settle } = render(MonolithParametersPage);
    http.expectOne('/api/v1/administration/parameters').flush([
      {
        key: 'PAR-06',
        name: 'Precio',
        description: '',
        kind: 'SYSTEM',
        valueType: 'INTEGER',
        editable: true,
        value: 10,
        version: 1,
      },
    ]);
    await settle();
    button(host, 'Ver y cambiar')?.click();
    await settle();
    http.expectOne('/api/v1/administration/parameters/PAR-06/history').flush({ items: [] });
    const input = host.querySelector<HTMLInputElement>('form input')!;
    input.value = 'diez';
    input.dispatchEvent(new Event('input'));
    await settle();
    host.querySelector('form')?.dispatchEvent(new Event('submit'));
    await settle();

    http.expectNone('/api/v1/administration/parameters/PAR-06');
    expect(host.querySelector('[role="alert"]')).not.toBeNull();
  });

  it('starts the terms form empty when there is no draft, without an error', async () => {
    const { http, host, settle } = render(MonolithAdminTermsPage);
    http.expectOne('/api/v1/terms/versions').flush({ items: [] });
    http.expectOne('/api/v1/terms/draft').flush(null, { status: 404, statusText: 'Not Found' });
    await settle();

    expect(host.querySelector('[role="alert"]')).toBeNull();
    expect(button(host, 'Publicar')?.disabled).toBe(true);
  });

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
