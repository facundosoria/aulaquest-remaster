import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { skipErrorToast } from '../../../core/http';
import type { Role } from '../../../core/models/auth.model';
import type { Page } from '../../../core/monolith/adapter';

export type AccountStatus =
  'PENDING_EMAIL' | 'PENDING_COURSE' | 'ACTIVE' | 'SUSPENDED' | 'DEACTIVATED';

export interface Account {
  id: string;
  email: string;
  firstNames: string;
  lastNames: string;
  role: Role;
  status: AccountStatus;
}

export interface Invitation {
  email: string;
  firstNames: string;
  lastNames: string;
  role: Role;
}

const ACCOUNTS = '/api/v1/accounts';

/** The accounts of the organization, as the monolith manages them. The screen explains errors. */
@Injectable({ providedIn: 'root' })
export class MonolithAdminAccountsApi {
  private readonly http = inject(HttpClient);

  list(page: number, size: number): Observable<Page<Account>> {
    return this.http.get<Page<Account>>(ACCOUNTS, {
      params: { page, size },
      context: skipErrorToast(),
    });
  }

  invite(invitation: Invitation): Observable<Account> {
    return this.http.post<Account>(`${ACCOUNTS}/invitations`, invitation, {
      context: skipErrorToast(),
    });
  }

  resend(id: string): Observable<void> {
    return this.http.post<void>(`${ACCOUNTS}/${id}/invitation`, {}, { context: skipErrorToast() });
  }

  cancel(id: string): Observable<void> {
    return this.http.delete<void>(`${ACCOUNTS}/${id}/invitation`, { context: skipErrorToast() });
  }

  changeRole(id: string, role: Role): Observable<Account> {
    return this.http.put<Account>(
      `${ACCOUNTS}/${id}/role`,
      { role },
      { context: skipErrorToast() },
    );
  }

  suspend(id: string): Observable<void> {
    return this.http.post<void>(`${ACCOUNTS}/${id}/suspension`, {}, { context: skipErrorToast() });
  }

  reactivate(id: string): Observable<void> {
    return this.http.delete<void>(`${ACCOUNTS}/${id}/suspension`, { context: skipErrorToast() });
  }

  deactivate(id: string, currentPassword: string, email: string): Observable<void> {
    return this.http.post<void>(
      `${ACCOUNTS}/${id}/deactivation`,
      { currentPassword, email },
      { context: skipErrorToast() },
    );
  }
}
