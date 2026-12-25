import { Location } from '@angular/common';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import {
  GenericButton,
  GenericButtonStyle,
  GenericCallout,
  GenericCheckbox,
  GenericInput,
} from '@2026-p4-fe/ui';

import { authScopedPath } from '../../../core/auth/auth-navigation.util';
import { TPipe } from '../../../core/i18n';
import { ApiError } from '../../../core/models/problem-details.model';
import { problemText } from '../../../core/monolith/problem-text';
import { I18nPort } from '../../../core/i18n';
import { organizationSlugFromUrl } from '../../../core/organization/organization-slug.util';
import { AuthShell } from '../ui/auth-shell/auth-shell';
import { CurrentTerms, MonolithAccountsApi } from './accounts.api';

/**
 * The link of the invitation mail in the monolith (`/activate?token=`): the person chooses a
 * password and, when the organization has published terms, accepts them in the same request.
 * Nothing is sent without a click, so a mail scanner does not spend the link.
 */
@Component({
  selector: 'app-monolith-activate',
  imports: [
    AuthShell,
    GenericButton,
    GenericButtonStyle,
    GenericCallout,
    GenericCheckbox,
    GenericInput,
    RouterLink,
    TPipe,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './activate.page.html',
  styleUrl: './account-screens.css',
})
export class MonolithActivatePage {
  private readonly i18n = inject(I18nPort);
  private readonly api = inject(MonolithAccountsApi);
  private readonly router = inject(Router);
  private readonly location = inject(Location);

  protected readonly loginUrl = authScopedPath(this.router, 'login');
  private readonly organization = organizationSlugFromUrl(this.router.url) ?? '';
  protected readonly token = inject(ActivatedRoute).snapshot.queryParamMap.get('token') ?? '';

  protected readonly password = signal('');
  protected readonly confirmation = signal('');
  protected readonly accepted = signal(false);
  protected readonly terms = signal<CurrentTerms | null>(null);
  protected readonly busy = signal(false);
  protected readonly done = signal(false);
  protected readonly errorText = signal<string | null>(null);

  constructor() {
    this.loadTerms();
  }

  protected get mismatch(): boolean {
    return this.confirmation() !== '' && this.confirmation() !== this.password();
  }

  protected get ready(): boolean {
    const terms = this.terms();
    return (
      this.token !== '' &&
      terms !== null &&
      this.password() !== '' &&
      this.confirmation() === this.password() &&
      (terms.version === null || this.accepted())
    );
  }

  protected submit(event: Event): void {
    event.preventDefault();
    if (!this.ready || this.busy()) return;
    this.busy.set(true);
    this.errorText.set(null);
    const version = this.terms()?.version;
    this.api
      .activate({
        token: this.token,
        password: this.password(),
        ...(version ? { termsVersion: version } : {}),
      })
      .subscribe({
        next: () => {
          this.busy.set(false);
          this.done.set(true);
          // The link is spent: it leaves the address bar and the history entry.
          this.location.replaceState(this.router.url.split('?')[0]);
        },
        error: (error: unknown) => {
          this.busy.set(false);
          this.errorText.set(problemText(error, this.i18n));
          // A newer text was published meanwhile: it is read again and must be accepted again.
          if (error instanceof ApiError && error.problem.type.endsWith('/terms-outdated')) {
            this.accepted.set(false);
            this.loadTerms();
          }
        },
      });
  }

  protected loadTerms(): void {
    this.api.currentTerms(this.organization).subscribe({
      next: terms => this.terms.set(terms),
      error: (error: unknown) => this.errorText.set(problemText(error, this.i18n)),
    });
  }
}
