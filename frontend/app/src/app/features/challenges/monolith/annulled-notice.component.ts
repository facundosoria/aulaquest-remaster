import { ChangeDetectionStrategy, Component, effect, inject, input, output } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { GenericCallout } from '@2026-p4-fe/ui';
import { forkJoin, map } from 'rxjs';

import { TPipe } from '../../../core/i18n';
import { MonolithChallengesApi } from './monolith-challenges.api';

/**
 * Says that an attempt was annulled, with the reason the teacher wrote: the old screens have no
 * way to tell either of the two.
 */
@Component({
  selector: 'app-monolith-annulled-notice',
  imports: [GenericCallout, TPipe],
  template: `
    @if (annulment.hasValue() && annulment.value().annulled) {
      <generic-callout tone="danger" [title]="'challenges.monolith.annulled.title' | t">
        <p>{{ 'challenges.monolith.annulled.lead' | t }}</p>
        @if (annulment.value().reason; as reason) {
          <p>{{ 'challenges.monolith.annulled.reason' | t: { reason } }}</p>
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
