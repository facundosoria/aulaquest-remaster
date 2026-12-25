import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { GenericButton, GenericCallout, GenericInput } from '@2026-p4-fe/ui';

import { authScopedPath, defaultAuthenticatedPath } from '../../../core/auth/auth-navigation.util';
import { AuthService } from '../../../core/auth/auth.service';
import { I18nPort, TPipe } from '../../../core/i18n';
import { problemText } from '../../../core/monolith/problem-text';
import { TokenStoreService } from '../../../core/services/token-store.service';
import { AuthShell } from '../ui/auth-shell/auth-shell';
import { AvailableCohort, MonolithAccountsApi, OwnEnrollment } from './accounts.api';

/**
 * Where a student enrolls in the monolith, and where one without a course yet waits: confirm a
 * cohort that already lists them, or ask to join with the code and wait for the teacher.
 */
@Component({
  selector: 'app-monolith-enrollment',
  imports: [AuthShell, GenericButton, GenericCallout, GenericInput, TPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './enrollment.page.html',
  styleUrl: './account-screens.css',
})
export class MonolithEnrollmentPage {
  private readonly api = inject(MonolithAccountsApi);
  private readonly auth = inject(AuthService);
  private readonly tokenStore = inject(TokenStoreService);
  private readonly router = inject(Router);
  private readonly i18n = inject(I18nPort);

  protected readonly available = signal<AvailableCohort[]>([]);
  protected readonly enrollments = signal<OwnEnrollment[]>([]);
  protected readonly code = signal('');
  protected readonly studentNumber = signal('');
  protected readonly busy = signal(false);
  protected readonly notice = signal<string | null>(null);
  protected readonly errorText = signal<string | null>(null);

  constructor() {
    this.load();
  }

  protected get waitingForCourse(): boolean {
    return this.tokenStore.accountStatus() !== 'ACTIVE';
  }

  protected confirm(cohort: AvailableCohort): void {
    this.send(cohort.invitationCode, cohort.studentNumber);
  }

  protected submit(event: Event): void {
    event.preventDefault();
    const code = this.code().trim();
    if (!code) return;
    this.send(code, this.studentNumber().trim() || null);
  }

  /** Reads the session again: an approval turns the account active. */
  protected check(): void {
    this.errorText.set(null);
    this.auth.restoreSession().subscribe(() => {
      if (!this.waitingForCourse) this.goHome();
      else {
        this.notice.set(this.i18n.t('auth.monolith.enrollment.stillWaiting'));
        this.load();
      }
    });
  }

  protected goHome(): void {
    void this.router.navigateByUrl(defaultAuthenticatedPath(this.router));
  }

  protected logout(): void {
    const loginUrl = authScopedPath(this.router, 'login');
    this.auth.logout().subscribe({
      next: () => void this.router.navigateByUrl(loginUrl),
      error: () => void this.router.navigateByUrl(loginUrl),
    });
  }

  private send(code: string, studentNumber: string | null): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.errorText.set(null);
    this.notice.set(null);
    this.api.enroll(code, studentNumber).subscribe({
      next: enrollment => {
        this.busy.set(false);
        this.code.set('');
        this.studentNumber.set('');
        const validated = enrollment.status === 'VALIDATED';
        this.notice.set(
          this.i18n.t(`auth.monolith.enrollment.${validated ? 'validated' : 'requested'}`),
        );
        if (validated && this.waitingForCourse) this.check();
        else this.load();
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.errorText.set(problemText(error, this.i18n));
      },
    });
  }

  private load(): void {
    const failed = (error: unknown) => this.errorText.set(problemText(error, this.i18n));
    this.api
      .availableCohorts()
      .subscribe({ next: list => this.available.set(list), error: failed });
    this.api
      .ownEnrollments()
      .subscribe({ next: list => this.enrollments.set(list), error: failed });
  }

  protected get pendingCount(): number {
    return this.enrollments().filter(enrollment => enrollment.status === 'PENDING').length;
  }
}
