import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { GenericButton, GenericButtonStyle, GenericCallout, GenericInput } from '@2026-p4-fe/ui';

import { authScopedPath } from '../../../core/auth/auth-navigation.util';
import { TPipe } from '../../../core/i18n';
import { problemText } from '../../../core/monolith/problem-text';
import { I18nPort } from '../../../core/i18n';
import { organizationSlugFromUrl } from '../../../core/organization/organization-slug.util';
import { AuthShell } from '../ui/auth-shell/auth-shell';
import { MonolithAccountsApi } from './accounts.api';

/**
 * A student on a course list asks for the activation link with the code of the course. The
 * monolith answers the same whether the address is on a list or not, and so does this screen.
 */
@Component({
  selector: 'app-monolith-register',
  imports: [
    AuthShell,
    GenericButton,
    GenericButtonStyle,
    GenericCallout,
    GenericInput,
    RouterLink,
    TPipe,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './register.page.html',
  styleUrl: './account-screens.css',
})
export class MonolithRegisterPage {
  private readonly i18n = inject(I18nPort);
  private readonly api = inject(MonolithAccountsApi);
  private readonly router = inject(Router);

  protected readonly loginUrl = authScopedPath(this.router, 'login');
  private readonly organization = organizationSlugFromUrl(this.router.url) ?? '';

  protected readonly code = signal('');
  protected readonly email = signal('');
  protected readonly busy = signal(false);
  protected readonly sentTo = signal<string | null>(null);
  protected readonly errorText = signal<string | null>(null);

  protected submit(event: Event): void {
    event.preventDefault();
    const invitationCode = this.code().trim();
    const email = this.email().trim();
    if (!invitationCode || !email || this.busy()) return;
    this.busy.set(true);
    this.errorText.set(null);
    this.api.register({ organization: this.organization, invitationCode, email }).subscribe({
      next: () => {
        this.busy.set(false);
        this.sentTo.set(email);
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.errorText.set(problemText(error, this.i18n));
      },
    });
  }
}
