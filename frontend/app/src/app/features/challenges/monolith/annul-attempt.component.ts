import { ChangeDetectionStrategy, Component, inject, input, output, signal } from '@angular/core';
import {
  GenericButton,
  GenericCallout,
  GenericCard,
  GenericConfirmModal,
  GenericTextarea,
} from '@2026-p4-fe/ui';

import { I18nPort, TPipe } from '../../../core/i18n';
import { MonolithChallengesApi, problemText } from './monolith-challenges.api';

/** Annulling a delivered attempt: the monolith asks for a reason and it cannot be undone here. */
@Component({
  selector: 'app-monolith-annul-attempt',
  imports: [
    GenericButton,
    GenericCallout,
    GenericCard,
    GenericConfirmModal,
    GenericTextarea,
    TPipe,
  ],
  template: `
    <generic-card>
      <h2>{{ 'challenges.monolith.annul.heading' | t }}</h2>
      <p>{{ 'challenges.monolith.annul.lead' | t }}</p>
      @if (error()) {
        <generic-callout
          tone="danger"
          [live]="true"
          [title]="'challenges.monolith.annul.failed' | t"
        >
          <p>{{ error() }}</p>
        </generic-callout>
      }
      <generic-textarea
        [label]="'challenges.monolith.annul.reason' | t"
        [value]="reason()"
        (valueChange)="reason.set($event)"
        [maxLength]="500"
        [showCount]="true"
        [rows]="3"
      />
      <generic-button
        variant="danger"
        [disabled]="busy() || !reason().trim()"
        (click)="asking.set(true)"
      >
        {{ 'challenges.monolith.annul.action' | t }}
      </generic-button>
    </generic-card>
    @if (asking()) {
      <generic-confirm-modal
        destructive
        [open]="true"
        [title]="'challenges.monolith.annul.confirmTitle' | t"
        [message]="'challenges.monolith.annul.confirmMessage' | t"
        [confirmLabel]="'challenges.monolith.annul.confirm' | t"
        [cancelLabel]="'challenges.monolith.annul.cancel' | t"
        (confirmed)="annul()"
        (cancelled)="asking.set(false)"
      />
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AnnulAttemptComponent {
  private readonly api = inject(MonolithChallengesApi);
  private readonly i18n = inject(I18nPort);

  readonly attemptId = input.required<string>();
  readonly annulled = output();

  readonly reason = signal('');
  readonly asking = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');

  annul(): void {
    this.asking.set(false);
    this.busy.set(true);
    this.error.set('');
    this.api.annul(this.attemptId(), this.reason().trim()).subscribe({
      next: () => this.annulled.emit(),
      error: (e: unknown) => {
        this.busy.set(false);
        this.error.set(problemText(e, this.i18n));
      },
    });
  }
}
