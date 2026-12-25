import { ChangeDetectionStrategy, Component, effect, inject, output } from '@angular/core';
import { GenericButton, GenericCallout, GenericSpinner } from '@2026-p4-fe/ui';

import { TPipe } from '../../../core/i18n';
import { TermsService } from '../data-access/terms.service';

/**
 * The whole text a person is asked to accept, on the page and before the button. The version is
 * only reported once its text is on screen: nobody accepts what they cannot read.
 */
@Component({
  selector: 'app-monolith-terms-text',
  imports: [GenericButton, GenericCallout, GenericSpinner, TPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (terms.isLoading()) {
      <generic-spinner size="md" [label]="'auth.acceptTerms.title' | t" />
    } @else if (text()) {
      @if (terms.value()?.changeSummary; as summary) {
        <p class="hint">{{ summary }}</p>
      }
      <div
        class="terms-text"
        tabindex="0"
        role="region"
        [attr.aria-label]="'auth.acceptTerms.title' | t"
        [textContent]="text()"
      ></div>
    } @else {
      <div class="stack">
        <generic-callout tone="danger" role="alert">
          {{ 'auth.monolith.terms.unavailable' | t }}
        </generic-callout>
        <generic-button variant="secondary" size="sm" (click)="terms.reload()">
          {{ 'auth.accountPending.retry' | t }}
        </generic-button>
      </div>
    }
  `,
  styleUrl: './account-screens.css',
})
export class MonolithTermsText {
  protected readonly terms = inject(TermsService).currentTermsResource();
  readonly versionResolved = output<string | null>();

  /** Empty while there is no text to show: loading, failed or blank. */
  protected text(): string {
    return this.terms.error() ? '' : (this.terms.value()?.sections.STUDENT ?? '');
  }

  constructor() {
    effect(() => {
      const shown = !this.terms.isLoading() && this.text() !== '';
      this.versionResolved.emit(shown ? (this.terms.value()?.versionCode ?? null) : null);
    });
  }
}
