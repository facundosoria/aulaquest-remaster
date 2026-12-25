import { Location } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { describe, expect, it, vi } from 'vitest';

import { provideSpanishI18n } from '../../../core/i18n/i18n-testing';
import { MonolithActivatePage } from './activate.page';

describe('account activation of the monolith', () => {
  it('takes the spent token out of the address bar', () => {
    TestBed.configureTestingModule({
      imports: [MonolithActivatePage],
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        provideSpanishI18n(),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { queryParamMap: convertToParamMap({ token: 'abc' }) } },
        },
      ],
    });
    vi.spyOn(TestBed.inject(Router), 'url', 'get').mockReturnValue('/o/demo/activate?token=abc');
    const replace = vi.spyOn(TestBed.inject(Location), 'replaceState');
    const http = TestBed.inject(HttpTestingController);
    const page = TestBed.createComponent(MonolithActivatePage).componentInstance as unknown as {
      password: { set(value: string): void };
      confirmation: { set(value: string): void };
      submit(event: Event): void;
    };
    http.expectOne(call => call.url.endsWith('/terms')).flush({ version: null });
    page.password.set('una-clave-larga');
    page.confirmation.set('una-clave-larga');

    page.submit(new Event('submit'));
    http.expectOne(call => call.url.endsWith('/activation')).flush(null);

    expect(replace).toHaveBeenCalledWith('/o/demo/activate');
  });
});
