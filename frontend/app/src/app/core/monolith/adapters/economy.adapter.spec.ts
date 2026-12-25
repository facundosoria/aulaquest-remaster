import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';

import { adapterInterceptor } from '../monolith.interceptor';
import { ECONOMY_ROUTES } from './economy.adapter';

const OLD = '/api/accounting/courses/c1/accounts/me';
const API = '/api/v1/economy/cohorts/c1/accounts/me';

const coin = (id: string, type: string, amount: number, at: string, reversalOf?: string) => ({
  id,
  type,
  amount,
  balanceAfter: 0,
  description: null,
  reversalOf: reversalOf ?? null,
  createdAt: at,
});
/** The fields of the answers these tests look at. */
interface Answer {
  totalElements?: number;
  content: { coins?: { movementType: string }; lives?: { movementType: string } }[];
}
const page = (items: unknown[]) => ({ items, page: 0, size: 100, totalItems: items.length });

describe('economy adapter', () => {
  let http: HttpClient;
  let backend: HttpTestingController;
  let answer: Answer;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(ECONOMY_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  const get = (url: string, params: Record<string, string | number> = {}) =>
    http.get<Answer>(url, { params }).subscribe(v => (answer = v));
  const flush = (path: string, body: unknown) =>
    backend.expectOne(r => r.url === `${API}${path}`).flush(body as object);

  function ledgers() {
    flush(
      '/coin-movements',
      page([
        coin('a', 'CHALLENGE_CREDIT', 500, '2026-01-01T00:00:00Z'),
        coin('b', 'PURCHASE_DEBIT', -350, '2026-01-03T00:00:00Z'),
        coin('c', 'REVERSAL', 350, '2026-01-04T00:00:00Z', 'b'),
      ]),
    );
    flush(
      '/life-movements',
      page([
        {
          id: 'l',
          type: 'CHALLENGE_DEBIT',
          quantity: -1,
          livesAfter: 2,
          createdAt: '2026-01-02T00:00:00Z',
        },
      ]),
    );
  }

  it('merges coins and lives, newest first, with the old type names', () => {
    get(`${OLD}/movements`, { page: 0, size: 3 });
    ledgers();
    expect(answer.totalElements).toBe(4);
    expect(answer.content.map(r => (r.coins ?? r.lives)?.movementType)).toEqual([
      'COINS_REVERSAL',
      'DIRECT_PURCHASE_DEBIT',
      'CHALLENGE_DEDUCT',
    ]);
  });

  it('adds up the totals: a reversal counts against what it reverses', () => {
    get(`${OLD}/economy-summary`);
    flush('', { balance: 500, lives: 2, reservedLives: 0, maxLives: 3, status: 'OPEN' });
    ledgers();
    expect(answer).toMatchObject({ coinsEarned: 500, coinsSpent: 0, livesLost: 1 });
  });

  it('answers an empty inventory as an empty list', () => {
    get(`${OLD}/items`);
    flush('/items', page([]));
    expect(answer).toEqual({ items: [] });
  });
});
