import { DatePipe } from '@angular/common';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, signal } from '@angular/core';
import {
  GenericButton,
  GenericCallout,
  GenericCard,
  GenericCheckbox,
  GenericInput,
  GenericTextarea,
  GenericTitle,
} from '@2026-p4-fe/ui';

import { skipErrorToast } from '../../../core/http';
import { I18nPort, TPipe } from '../../../core/i18n';
import { ApiError } from '../../../core/models/problem-details.model';
import type { Page } from '../../../core/monolith/adapter';
import { problemText } from '../../../core/monolith/problem-text';

interface Draft {
  id: string;
  revision: number;
  content: string;
  summary: string | null;
}

interface Version {
  version: number;
  publishedAt: string;
  requiredFrom: string;
  accepted: number;
  missing: number;
}

const TERMS = '/api/v1/terms';

/**
 * Writing and publishing the terms of the organization: one draft, published with a grace period.
 * The old screen assumes scheduling, cancelling and a text per role, which the monolith lacks.
 */
@Component({
  selector: 'app-monolith-admin-terms',
  imports: [
    DatePipe,
    GenericButton,
    GenericCallout,
    GenericCard,
    GenericCheckbox,
    GenericInput,
    GenericTextarea,
    GenericTitle,
    TPipe,
  ],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './terms.page.html',
  styleUrl: './admin-screens.css',
})
export class MonolithAdminTermsPage {
  private readonly http = inject(HttpClient);
  private readonly i18n = inject(I18nPort);

  protected readonly versions = signal<Version[]>([]);
  private readonly draft = signal<Draft | null>(null);
  protected readonly content = signal('');
  protected readonly summary = signal('');
  protected readonly graceDays = signal('15');
  protected readonly accept = signal(false);
  protected readonly busy = signal(false);
  protected readonly notice = signal<string | null>(null);
  protected readonly errorText = signal<string | null>(null);

  constructor() {
    this.loadVersions();
    this.http.get<Draft>(`${TERMS}/draft`, { context: skipErrorToast() }).subscribe({
      next: draft => this.keep(draft),
      // No draft yet is not an error: the form starts empty.
      error: (error: unknown) => {
        if (!isNotFound(error)) this.errorText.set(problemText(error, this.i18n));
      },
    });
  }

  protected get hasDraft(): boolean {
    return this.draft() !== null;
  }

  protected save(): void {
    this.send(() => this.saveDraft().subscribe(this.done('saved', draft => this.keep(draft))));
  }

  /** Saves what is on screen and publishes exactly that. */
  protected publish(): void {
    this.send(() =>
      this.saveDraft().subscribe({
        next: draft => {
          this.keep(draft);
          this.http
            .post<Version>(
              `${TERMS}/versions`,
              {
                draftId: draft.id,
                draftRevision: draft.revision,
                graceDays: Number(this.graceDays()),
                accept: this.accept(),
              },
              { context: skipErrorToast() },
            )
            .subscribe(
              this.done('published', () => {
                this.draft.set(null);
                this.content.set('');
                this.summary.set('');
                this.accept.set(false);
                this.loadVersions();
              }),
            );
        },
        error: (error: unknown) => this.fail(error),
      }),
    );
  }

  protected discard(): void {
    const draft = this.draft();
    if (!draft) return;
    this.send(() =>
      this.http
        .delete(`${TERMS}/draft`, {
          params: { id: draft.id, revision: draft.revision },
          context: skipErrorToast(),
        })
        .subscribe(
          this.done('discarded', () => {
            this.draft.set(null);
            this.content.set('');
            this.summary.set('');
          }),
        ),
    );
  }

  private saveDraft() {
    const draft = this.draft();
    return this.http.put<Draft>(
      `${TERMS}/draft`,
      {
        id: draft?.id,
        revision: draft?.revision,
        content: this.content(),
        summary: this.summary().trim() || null,
      },
      { context: skipErrorToast() },
    );
  }

  private send(request: () => unknown): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.notice.set(null);
    this.errorText.set(null);
    request();
  }

  private done<T>(key: string, then: (value: T) => void) {
    return {
      next: (value: T) => {
        this.busy.set(false);
        this.notice.set(this.i18n.t(`auth.monolith.publish.done.${key}`));
        then(value);
      },
      error: (error: unknown) => this.fail(error),
    };
  }

  private fail(error: unknown): void {
    this.busy.set(false);
    this.errorText.set(problemText(error, this.i18n));
  }

  private keep(draft: Draft): void {
    this.draft.set(draft);
    this.content.set(draft.content);
    this.summary.set(draft.summary ?? '');
  }

  private loadVersions(): void {
    this.http.get<Page<Version>>(`${TERMS}/versions`, { context: skipErrorToast() }).subscribe({
      next: page => this.versions.set(page.items),
      error: (error: unknown) => this.errorText.set(problemText(error, this.i18n)),
    });
  }
}

function isNotFound(error: unknown): boolean {
  return (
    (error instanceof ApiError && error.problem.status === 404) ||
    (error instanceof HttpErrorResponse && error.status === 404)
  );
}
