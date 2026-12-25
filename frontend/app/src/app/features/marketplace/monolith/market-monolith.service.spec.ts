import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';

import { MarketMonolithService } from './market-monolith.service';

describe('MarketMonolithService', () => {
  let market: MarketMonolithService;
  let backend: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    market = TestBed.inject(MarketMonolithService);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('buys with the key of the attempt, so a retry is charged once', () => {
    market.buy('c1', 'o1', 'k1').subscribe();
    const call = backend.expectOne('/api/v1/market/cohorts/c1/orders');
    expect(call.request.body).toEqual({ offerId: 'o1', idempotencyKey: 'k1' });
    call.flush({});
  });

  it('asks for the purchases of one course', () => {
    market.orders('c1').subscribe();
    const call = backend.expectOne(r => r.url === '/api/v1/market/orders/me');
    expect(call.request.params.get('cohortId')).toBe('c1');
    call.flush({ items: [] });
  });
});
