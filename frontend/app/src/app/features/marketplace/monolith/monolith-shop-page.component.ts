import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute } from '@angular/router';
import { GenericInput, GenericSelect, GenericTextarea } from '@2026-p4-fe/ui';

import { TPipe } from '../../../core/i18n';
import { refusalOf } from '../../../core/monolith/refusal';
import { MarketMonolithService, Offer, OfferDraft, Template } from './market-monolith.service';
import { routeCohort } from './route-cohort';

interface Form {
  /** `null` publishes a new offer. */
  offerId: string | null;
  templateKey: string;
  name: string;
  description: string;
  price: string;
  totalStock: string;
}

/** Teacher side of the store of a course on the monolith: publish, edit and pause offers. */
@Component({
  selector: 'app-monolith-shop-page',
  imports: [GenericInput, GenericSelect, GenericTextarea, TPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: './monolith-market.css',
  template: `
    <h2>{{ 'marketplace.monolith.offers' | t }}</h2>
    @if (done(); as message) {
      <p role="status">{{ message | t }}</p>
    }
    @if (error(); as message) {
      <p class="error" role="alert">{{ message }}</p>
    }
    @if (form(); as f) {
      <form (submit)="save($event)">
        @if (f.offerId === null) {
          <generic-select
            [label]="'marketplace.monolith.template' | t"
            [options]="templateOptions()"
            [value]="f.templateKey"
            (valueChange)="pick($event)"
          />
        }
        <generic-input
          [label]="'marketplace.monolith.name' | t"
          [value]="f.name"
          (valueChange)="patch({ name: $event })"
        />
        <generic-textarea
          [label]="'marketplace.monolith.description' | t"
          [rows]="2"
          [value]="f.description"
          (valueChange)="patch({ description: $event })"
        />
        <generic-input
          inputmode="numeric"
          [label]="'marketplace.monolith.price' | t"
          [value]="f.price"
          (valueChange)="patch({ price: $event })"
        />
        <generic-input
          inputmode="numeric"
          [label]="'marketplace.monolith.stock' | t"
          [hint]="'marketplace.monolith.stockHint' | t"
          [value]="f.totalStock"
          (valueChange)="patch({ totalStock: $event })"
        />
        <div class="actions">
          <button type="submit" class="tpi-btn tpi-btn-primary" [disabled]="busy()">
            {{ (f.offerId ? 'marketplace.monolith.save' : 'marketplace.monolith.publish') | t }}
          </button>
          <button type="button" class="tpi-btn tpi-btn-ghost" (click)="form.set(null)">
            {{ 'marketplace.monolith.cancel' | t }}
          </button>
        </div>
      </form>
    } @else {
      <div class="actions">
        <button
          type="button"
          class="tpi-btn tpi-btn-primary"
          [disabled]="!templates().length"
          (click)="create()"
        >
          {{ 'marketplace.monolith.newOffer' | t }}
        </button>
      </div>
    }
    <ul>
      @for (offer of offers(); track offer.id) {
        <li>
          <h3>{{ offer.name }}</h3>
          <p>{{ offer.description }}</p>
          <p class="price">{{ 'marketplace.monolith.coins' | t: { count: offer.price } }}</p>
          <p class="muted">
            {{ (offer.active ? 'marketplace.monolith.active' : 'marketplace.monolith.paused') | t }}
            · {{ 'marketplace.monolith.sold' | t: { count: offer.unitsSold } }}
            @if (offer.availableStock !== null) {
              · {{ 'marketplace.monolith.left' | t: { count: offer.availableStock } }}
            }
          </p>
          <div class="actions">
            <button type="button" class="tpi-btn tpi-btn-ghost" (click)="change(offer)">
              {{ 'marketplace.monolith.edit' | t }}
            </button>
            <button
              type="button"
              class="tpi-btn tpi-btn-ghost"
              [disabled]="busy()"
              (click)="toggle(offer)"
            >
              {{
                (offer.active ? 'marketplace.monolith.pause' : 'marketplace.monolith.resume') | t
              }}
            </button>
          </div>
        </li>
      }
    </ul>
    @if (loaded() && offers().length === 0) {
      <p class="muted">{{ 'marketplace.monolith.noOffers' | t }}</p>
    }
  `,
})
export class MonolithShopPageComponent {
  private readonly market = inject(MarketMonolithService);
  private readonly cohortId = routeCohort(inject(ActivatedRoute));

  /** Only what the monolith can sell today. */
  protected readonly templates = signal<Template[]>([]);
  protected readonly templateOptions = computed(() =>
    this.templates().map(t => ({ value: t.key, label: t.name })),
  );
  protected readonly offers = signal<Offer[]>([]);
  protected readonly loaded = signal(false);
  protected readonly form = signal<Form | null>(null);
  protected readonly busy = signal(false);
  protected readonly done = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.market.templates().subscribe({
      next: all => this.templates.set(all.filter(t => t.sellable)),
      error: error => this.error.set(refusalOf(error)),
    });
    this.load();
  }

  protected create(): void {
    this.clear();
    this.form.set({
      offerId: null,
      templateKey: '',
      name: '',
      description: '',
      price: '',
      totalStock: '',
    });
    this.pick(this.templates()[0].key);
  }

  protected change(offer: Offer): void {
    this.clear();
    this.form.set({
      offerId: offer.id,
      templateKey: '',
      name: offer.name,
      description: offer.description ?? '',
      price: String(offer.price),
      totalStock: offer.totalStock === null ? '' : String(offer.totalStock),
    });
  }

  /** A template fills the form with what it proposes. */
  protected pick(key: string | null): void {
    const template = this.templates().find(t => t.key === key);
    if (!template) return;
    this.patch({
      templateKey: template.key,
      name: template.name,
      description: template.description,
      price: String(template.defaultPrice),
    });
  }

  protected patch(changes: Partial<Form>): void {
    this.form.update(f => (f ? { ...f, ...changes } : f));
  }

  protected save(event: Event): void {
    event.preventDefault();
    const f = this.form();
    if (!f) return;
    // A text that is not a number goes as it is, so the monolith says what is wrong with it.
    const number = (text: string) =>
      text.trim() === '' ? undefined : Number.isNaN(Number(text)) ? (text as never) : Number(text);
    const offer: OfferDraft = {
      name: f.name,
      description: f.description,
      price: number(f.price),
      totalStock: number(f.totalStock),
    };
    this.send(
      f.offerId
        ? this.market.edit(this.cohortId, f.offerId, offer)
        : this.market.publish(this.cohortId, { ...offer, templateKey: f.templateKey }),
      f.offerId ? 'marketplace.monolith.saved' : 'marketplace.monolith.published',
    );
  }

  protected toggle(offer: Offer): void {
    this.clear();
    this.send(
      this.market.edit(this.cohortId, offer.id, { active: !offer.active }),
      'marketplace.monolith.saved',
    );
  }

  private send(request: ReturnType<MarketMonolithService['publish']>, message: string): void {
    this.busy.set(true);
    this.error.set(null);
    request.subscribe({
      next: () => {
        this.busy.set(false);
        this.form.set(null);
        this.done.set(message);
        this.load();
      },
      error: error => {
        this.busy.set(false);
        this.error.set(refusalOf(error));
      },
    });
  }

  private clear(): void {
    this.done.set(null);
    this.error.set(null);
  }

  private load(): void {
    this.market.offers(this.cohortId).subscribe({
      next: offers => {
        this.offers.set(offers);
        this.loaded.set(true);
      },
      error: error => this.error.set(refusalOf(error)),
    });
  }
}
