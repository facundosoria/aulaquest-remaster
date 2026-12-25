import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import {
  GenericButton,
  GenericCallout,
  GenericCard,
  GenericConfirmModal,
  GenericInput,
  GenericSelect,
  GenericTitle,
} from '@2026-p4-fe/ui';
import { Observable } from 'rxjs';

import { I18nPort, TPipe } from '../../../core/i18n';
import type { Role } from '../../../core/models/auth.model';
import { problemText } from '../../../core/monolith/problem-text';
import { TokenStoreService } from '../../../core/services/token-store.service';
import { Account, MonolithAdminAccountsApi } from './accounts.api';

const SIZE = 20;

/** Who may invite whom and who manages whom (`InvitationPolicy`, `AccountManagementPolicy`). */
const INVITES: Partial<Record<Role, Role[]>> = {
  ADMIN: ['STUDENT', 'PROFESSOR', 'GESTOR', 'ADMIN'],
  GESTOR: ['STUDENT', 'PROFESSOR', 'GESTOR'],
};
const MANAGES: Partial<Record<Role, Role[]>> = {
  ADMIN: ['STUDENT', 'PROFESSOR', 'GESTOR', 'ADMIN'],
  GESTOR: ['PROFESSOR', 'GESTOR'],
};

/**
 * Accounts in the monolith: the list, the invitation and what can be done with each one. The old
 * screens assume a whitelist, filters and per-account permissions that it does not have.
 */
@Component({
  selector: 'app-monolith-accounts',
  imports: [
    GenericButton,
    GenericCallout,
    GenericCard,
    GenericConfirmModal,
    GenericInput,
    GenericSelect,
    GenericTitle,
    TPipe,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './accounts.page.html',
  styleUrl: './admin-screens.css',
})
export class MonolithAccountsPage {
  private readonly api = inject(MonolithAdminAccountsApi);
  private readonly tokenStore = inject(TokenStoreService);
  private readonly i18n = inject(I18nPort);

  protected readonly accounts = signal<Account[]>([]);
  protected readonly page = signal(0);
  protected readonly total = signal(0);
  protected readonly pages = computed(() => Math.max(1, Math.ceil(this.total() / SIZE)));
  protected readonly busy = signal(false);
  protected readonly notice = signal<string | null>(null);
  protected readonly errorText = signal<string | null>(null);

  protected readonly email = signal('');
  protected readonly firstNames = signal('');
  protected readonly lastNames = signal('');
  protected readonly role = signal<Role>('STUDENT');

  /** The account whose deactivation is being confirmed, or suspension asked. */
  protected readonly deactivating = signal<Account | null>(null);
  protected readonly password = signal('');
  protected readonly typedEmail = signal('');
  /** The dialog closes before it reports the confirmation: the account is kept apart. */
  protected readonly suspending = signal<Account | null>(null);
  protected readonly confirmingSuspension = signal(false);

  private readonly myRole = computed(() => this.tokenStore.roles()[0]);

  constructor() {
    this.load();
  }

  protected roleOptions(roles = INVITES[this.myRole()] ?? []) {
    return roles.map(value => ({ value, label: this.i18n.t(`auth.monolith.roles.${value}`) }));
  }

  protected rolesFor(account: Account) {
    return this.roleOptions([
      ...new Set([account.role, ...(MANAGES[this.myRole()] ?? [])]),
    ] as Role[]);
  }

  protected manages(account: Account): boolean {
    return (
      account.id !== this.tokenStore.userId() &&
      (MANAGES[this.myRole()] ?? []).includes(account.role)
    );
  }

  protected invitesRole(account: Account): boolean {
    return (INVITES[this.myRole()] ?? []).includes(account.role);
  }

  protected setRole(value: string): void {
    this.role.set(value as Role);
  }

  protected invite(event: Event): void {
    event.preventDefault();
    const invitation = {
      email: this.email().trim(),
      firstNames: this.firstNames().trim(),
      lastNames: this.lastNames().trim(),
      role: this.role(),
    };
    this.run(this.api.invite(invitation), 'invited', () => {
      this.email.set('');
      this.firstNames.set('');
      this.lastNames.set('');
    });
  }

  protected resend(account: Account): void {
    this.run(this.api.resend(account.id), 'resent');
  }

  protected cancel(account: Account): void {
    this.run(this.api.cancel(account.id), 'cancelled');
  }

  protected changeRole(account: Account, role: string): void {
    if (role === account.role) return;
    this.run(this.api.changeRole(account.id, role as Role), 'roleChanged');
  }

  protected askToSuspend(account: Account): void {
    this.suspending.set(account);
    this.confirmingSuspension.set(true);
  }

  protected suspend(): void {
    const account = this.suspending();
    if (account) this.run(this.api.suspend(account.id), 'suspended');
  }

  protected reactivate(account: Account): void {
    this.run(this.api.reactivate(account.id), 'reactivated');
  }

  protected askToDeactivate(account: Account): void {
    this.deactivating.set(account);
    this.password.set('');
    this.typedEmail.set('');
    this.errorText.set(null);
  }

  protected deactivate(event: Event): void {
    event.preventDefault();
    const account = this.deactivating();
    if (!account) return;
    this.run(
      this.api.deactivate(account.id, this.password(), this.typedEmail().trim()),
      'deactivated',
      () => {
        this.deactivating.set(null);
        // The administrator's own password does not stay in memory.
        this.password.set('');
        this.typedEmail.set('');
      },
    );
  }

  protected go(page: number): void {
    this.page.set(page);
    this.load();
  }

  /** Every change shows its outcome and reads the list again, also when it is refused. */
  private run(change: Observable<unknown>, done: string, then: () => void = () => undefined): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.notice.set(null);
    this.errorText.set(null);
    change.subscribe({
      next: () => {
        this.busy.set(false);
        this.notice.set(this.i18n.t(`auth.monolith.accounts.done.${done}`));
        then();
        this.load();
      },
      error: (error: unknown) => {
        this.busy.set(false);
        this.errorText.set(problemText(error, this.i18n));
        this.load();
      },
    });
  }

  private load(): void {
    this.api.list(this.page(), SIZE).subscribe({
      next: page => {
        this.accounts.set(page.items);
        this.total.set(page.totalItems);
      },
      error: (error: unknown) => this.errorText.set(problemText(error, this.i18n)),
    });
  }
}
