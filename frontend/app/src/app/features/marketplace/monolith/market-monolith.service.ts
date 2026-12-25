import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, map } from 'rxjs';

import { skipErrorToast } from '../../../core/interceptors/auth.interceptor';

const API = '/api/v1/market';

export interface Template {
  key: string;
  name: string;
  description: string;
  defaultPrice: number;
  sellable: boolean;
}

export interface Offer {
  id: string;
  name: string;
  description: string | null;
  price: number;
  totalStock: number | null;
  availableStock: number | null;
  unitsSold: number;
  active: boolean;
  sellable: boolean;
}

export interface StoreOffer {
  id: string;
  name: string;
  description: string | null;
  price: number;
  availableStock: number | null;
  livesGranted: number | null;
  purchasable: boolean;
  unavailableReason: string | null;
}

export interface Order {
  id: string;
  offerName: string;
  price: number;
  createdAt: string;
}

export interface OfferDraft {
  templateKey?: string;
  name?: string;
  description?: string;
  price?: number;
  totalStock?: number;
  active?: boolean;
}

interface Page<T> {
  items: T[];
}

/** The store of the monolith: what a teacher publishes and a student buys. */
@Injectable({ providedIn: 'root' })
export class MarketMonolithService {
  private readonly http = inject(HttpClient);

  private get<T>(url: string, params: Record<string, string | number> = {}): Observable<T> {
    return this.http.get<T>(url, { params, context: skipErrorToast() });
  }

  private items<T>(url: string, params: Record<string, string | number> = {}): Observable<T[]> {
    return this.get<Page<T>>(url, { size: 100, ...params }).pipe(map(page => page.items));
  }

  templates(): Observable<Template[]> {
    return this.get<Template[]>(`${API}/templates`);
  }

  offers(cohortId: string): Observable<Offer[]> {
    return this.items<Offer>(`${API}/cohorts/${cohortId}/offers`);
  }

  publish(cohortId: string, offer: OfferDraft): Observable<Offer> {
    return this.http.post<Offer>(`${API}/cohorts/${cohortId}/offers`, offer, {
      context: skipErrorToast(),
    });
  }

  edit(cohortId: string, offerId: string, changes: OfferDraft): Observable<Offer> {
    return this.http.patch<Offer>(`${API}/cohorts/${cohortId}/offers/${offerId}`, changes, {
      context: skipErrorToast(),
    });
  }

  store(cohortId: string): Observable<StoreOffer[]> {
    return this.items<StoreOffer>(`${API}/cohorts/${cohortId}/store`);
  }

  buy(cohortId: string, offerId: string, idempotencyKey: string): Observable<Order> {
    return this.http.post<Order>(
      `${API}/cohorts/${cohortId}/orders`,
      { offerId, idempotencyKey },
      { context: skipErrorToast() },
    );
  }

  orders(cohortId: string): Observable<Order[]> {
    return this.items<Order>(`${API}/orders/me`, { cohortId });
  }

  wallet(cohortId: string): Observable<{ balance: number; lives: number; maxLives: number }> {
    return this.get(`/api/v1/economy/cohorts/${cohortId}/accounts/me`);
  }
}
