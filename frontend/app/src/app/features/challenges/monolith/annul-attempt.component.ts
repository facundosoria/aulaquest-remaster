import { ChangeDetectionStrategy, Component, inject, input, output, signal } from '@angular/core';
import {
  GenericButton,
  GenericCallout,
  GenericCard,
  GenericConfirmModal,
  GenericTextarea,
} from '@2026-p4-fe/ui';

import { MonolithChallengesApi, problemText } from './monolith-challenges.api';

/** Annulling a delivered attempt: the monolith asks for a reason and it cannot be undone here. */
@Component({
  selector: 'app-monolith-annul-attempt',
  imports: [GenericButton, GenericCallout, GenericCard, GenericConfirmModal, GenericTextarea],
  template: `
    <generic-card>
      <h2>Anular el intento</h2>
      <p>El intento deja de contar para la nota. El motivo queda en el historial.</p>
      @if (error()) {
        <generic-callout tone="danger" [live]="true" title="No se pudo anular">
          <p>{{ error() }}</p>
        </generic-callout>
      }
      <generic-textarea
        label="Motivo de la anulación"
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
        Anular intento
      </generic-button>
    </generic-card>
    @if (asking()) {
      <generic-confirm-modal
        destructive
        [open]="true"
        title="¿Anular este intento?"
        message="No se puede deshacer desde esta pantalla."
        confirmLabel="Anular"
        cancelLabel="Cancelar"
        (confirmed)="annul()"
        (cancelled)="asking.set(false)"
      />
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AnnulAttemptComponent {
  private readonly api = inject(MonolithChallengesApi);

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
        this.error.set(problemText(e));
      },
    });
  }
}
