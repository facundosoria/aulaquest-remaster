import { ChangeDetectionStrategy, Component, effect, inject, input, output } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { GenericCallout } from '@2026-p4-fe/ui';
import { forkJoin, map } from 'rxjs';

import { MonolithChallengesApi } from './monolith-challenges.api';

/**
 * Says that an attempt was annulled, with the reason the teacher wrote: the old screens have no
 * way to tell either of the two.
 */
@Component({
  selector: 'app-monolith-annulled-notice',
  imports: [GenericCallout],
  template: `
    @if (annulment.hasValue() && annulment.value().annulled) {
      <generic-callout tone="danger" title="Intento anulado">
        <p>No cuenta para la nota ni da XP.</p>
        @if (annulment.value().reason; as reason) {
          <p>Motivo: {{ reason }}</p>
        }
      </generic-callout>
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class AnnulledNoticeComponent {
  private readonly api = inject(MonolithChallengesApi);

  readonly attemptId = input.required<string>();
  /** So the page can leave out what says the attempt counts. */
  readonly annulledChange = output<boolean>();

  readonly annulment = rxResource({
    params: () => this.attemptId(),
    stream: ({ params }) =>
      forkJoin([this.api.attempt(params), this.api.revisions(params)]).pipe(
        map(([attempt, revisions]) => ({
          annulled: !!attempt.annulledAt,
          reason: revisions.find(r => r.kind === 'ANNULMENT')?.reason ?? null,
        })),
      ),
  });

  constructor() {
    effect(() => {
      if (this.annulment.hasValue()) this.annulledChange.emit(this.annulment.value().annulled);
    });
  }
}
