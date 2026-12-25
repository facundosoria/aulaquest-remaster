import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';

import { TPipe } from '../../../core/i18n';
import { AccountingService } from '../../accounting/data-access/accounting.service';
import { refusalOf } from '../../../core/monolith/refusal';
import { MarketMonolithService, Order, StoreOffer } from './market-monolith.service';
import { routeCohort } from './route-cohort';

/** Reasons the store gives for not selling an offer, with their own sentence. */
const KNOWN_REASONS = new Set(['SOLD_OUT', 'INACTIVE', 'EXPIRED', 'COHORT_NOT_ACTIVE']);

/** Student store of a course on the monolith: balance, offers and what was bought. */
@Component({
  selector: 'app-monolith-store-page',
  imports: [DatePipe, RouterLink, TPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './monolith-market.css',
  template: `
    <h2>{{ 'marketplace.monolith.store' | t }}</h2>
    @if (wallet(); as w) {
      <p data-testid="store-wallet">
        {{
          'marketplace.monolith.wallet' | t: { coins: w.balance, lives: w.lives, max: w.maxLives }
        }}
        ·
        <a routerLink="/accounting" [queryParams]="{ course: cohortId }">
          {{ 'marketplace.monolith.movements' | t }}
        </a>
      </p>
    }
    @if (done(); as name) {
      <p role="status">{{ 'marketplace.monolith.bought' | t: { name: name } }}</p>
    }
    @if (error(); as message) {
      <p class="error" role="alert">{{ message }}</p>
    }
    <ul>
      @for (offer of offers(); track offer.id) {
        <li>
          <h3>{{ offer.name }}</h3>
          <p>{{ offer.description }}</p>
          <p class="price">{{ 'marketplace.monolith.coins' | t: { count: offer.price } }}</p>
          @if (offer.availableStock !== null) {
            <p class="muted">
              {{ 'marketplace.monolith.left' | t: { count: offer.availableStock } }}
            </p>
          }
          @if (!offer.purchasable) {
            <p class="muted">{{ reason(offer) | t }}</p>
          }
          <div class="actions">
            @if (confirming() === offer.id) {
              <button
                type="button"
                class="tpi-btn tpi-btn-primary"
                [disabled]="busy()"
                (click)="buy(offer)"
              >
                {{ 'marketplace.monolith.confirm' | t: { count: offer.price } }}
              </button>
              <button
                type="button"
                class="tpi-btn tpi-btn-ghost"
                [disabled]="busy()"
                (click)="confirming.set(null)"
              >
                {{ 'marketplace.monolith.cancel' | t }}
              </button>
            } @else {
              <button
                type="button"
                class="tpi-btn tpi-btn-primary"
                [disabled]="!offer.purchasable"
                (click)="ask(offer)"
              >
                {{ 'marketplace.monolith.buy' | t }}
              </button>
            }
          </div>
        </li>
      }
    </ul>
    @if (loaded() && offers().length === 0) {
      <p class="muted">{{ 'marketplace.monolith.emptyStore' | t }}</p>
    }
    <h2>{{ 'marketplace.monolith.myOrders' | t }}</h2>
    @if (orders().length) {
      <table>
        <tbody>
          @for (order of orders(); track order.id) {
            <tr>
              <td>{{ order.offerName }}</td>
              <td>{{ 'marketplace.monolith.coins' | t: { count: order.price } }}</td>
              <td>{{ order.createdAt | date: 'dd/MM/yyyy HH:mm' }}</td>
            </tr>
          }
        </tbody>
      </table>
    } @else {
      <p class="muted">{{ 'marketplace.monolith.noOrders' | t }}</p>
    }
  `,
})
export class MonolithStorePageComponent {
  private readonly market = inject(MarketMonolithService);
  private readonly accounting = inject(AccountingService);
  protected readonly cohortId = routeCohort(inject(ActivatedRoute));

  protected readonly wallet = signal<{ balance: number; lives: number; maxLives: number } | null>(
    null,
  );
  protected readonly offers = signal<StoreOffer[]>([]);
  protected readonly orders = signal<Order[]>([]);
  protected readonly loaded = signal(false);
  protected readonly confirming = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly done = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  /** Kept while the same purchase is retried, so it is charged once. */
  private key = '';

  constructor() {
    this.load();
  }

  protected reason(offer: StoreOffer): string {
    const known = offer.unavailableReason && KNOWN_REASONS.has(offer.unavailableReason);
    return `marketplace.monolith.reason.${known ? offer.unavailableReason : 'OTHER'}`;
  }

  protected ask(offer: StoreOffer): void {
    this.key = crypto.randomUUID();
    this.error.set(null);
    this.done.set(null);
    this.confirming.set(offer.id);
  }

  protected buy(offer: StoreOffer): void {
    this.busy.set(true);
    this.market.buy(this.cohortId, offer.id, this.key).subscribe({
      next: () => {
        this.busy.set(false);
        this.confirming.set(null);
        this.error.set(null);
        this.done.set(offer.name);
        // The pill of the topbar shows these coins and lives.
        this.accounting.refresh();
        this.load();
      },
      error: error => {
        this.busy.set(false);
        this.error.set(refusalOf(error));
        this.load();
      },
    });
  }

  private load(): void {
    const failed = (error: unknown) => this.error.set(refusalOf(error));
    this.market.wallet(this.cohortId).subscribe({ next: w => this.wallet.set(w), error: failed });
    this.market.store(this.cohortId).subscribe({
      next: offers => {
        this.offers.set(offers);
        this.loaded.set(true);
      },
      error: failed,
    });
    this.market.orders(this.cohortId).subscribe({ next: o => this.orders.set(o), error: failed });
  }
}
