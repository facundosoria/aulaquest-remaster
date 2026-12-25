import {
  ChangeDetectionStrategy,
  Component,
  inject,
  input,
  linkedSignal,
  output,
  signal,
} from '@angular/core';
import { finalize } from 'rxjs';

import { GenericButton, GenericCallout, GenericCard, GenericInput } from '@2026-p4-fe/ui';

import { I18nPort, TPipe } from '../../../../core/i18n';
import { problemText } from '../../../../core/monolith/problem-text';
import { CohortContextFacade } from '../../data-access/cohort-context.facade';
import type { CourseCohortDetail } from '../../data-access/cohort-detail.models';
import { readCohortSettings } from '../../data-access/cohort-settings.models';
import { CoursesService } from '../../data-access/courses.service';

/** What the monolith lets change in a cohort: its name, its dates and its enrollment. */
@Component({
  selector: 'app-monolith-cohort-settings',
  imports: [GenericButton, GenericCallout, GenericCard, GenericInput, TPipe],
  template: `
    <generic-card padding="md">
      <form class="fields" (submit)="save($event)" novalidate>
        @if (error()) {
          <generic-callout tone="danger">{{ error() }}</generic-callout>
        }
        <generic-input
          [label]="'courses.cohortForm.courseName' | t"
          [maxlength]="50"
          [disabled]="readOnly() || saving()"
          [(value)]="name"
        />
        <generic-input
          type="date"
          [label]="'courses.cohortForm.startDate' | t"
          [disabled]="readOnly() || saving()"
          [(value)]="startDate"
        />
        <generic-input
          type="date"
          [label]="'courses.cohortForm.endDate' | t"
          [disabled]="readOnly() || saving()"
          [(value)]="endDate"
        />
        <generic-input
          type="date"
          [label]="'courses.cohortForm.enrollmentStart' | t"
          [disabled]="readOnly() || saving()"
          [(value)]="opens"
        />
        <generic-input
          type="date"
          [label]="'courses.cohortForm.enrollmentDeadline' | t"
          [disabled]="readOnly() || saving()"
          [(value)]="closes"
        />
        <generic-input
          type="number"
          [label]="'courses.cohortForm.maxStudentsCompact' | t"
          [min]="1"
          [disabled]="readOnly() || saving()"
          [(value)]="capacity"
        />
        @if (!readOnly()) {
          <generic-button type="submit" [disabled]="saving()">
            {{ (saving() ? 'courses.common.saving' : 'courses.sectionForm.saveChanges') | t }}
          </generic-button>
        }
        @if (saved()) {
          <p role="status">{{ 'courses.settings.monolithSaved' | t }}</p>
        }
      </form>
    </generic-card>
  `,
  styles: `
    .fields {
      display: grid;
      gap: var(--space-3, 12px);
      max-width: 32rem;
    }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class MonolithCohortSettingsComponent {
  private readonly service = inject(CoursesService);
  private readonly facade = inject(CohortContextFacade);
  private readonly i18n = inject(I18nPort);

  readonly cohort = input.required<CourseCohortDetail>();
  readonly readOnly = input(false);
  readonly changed = output<void>();

  private readonly settings = (): ReturnType<typeof readCohortSettings> =>
    readCohortSettings(this.cohort().settings);

  readonly name = linkedSignal(() => this.settings().displayName ?? '');
  readonly startDate = linkedSignal(() => this.cohort().startDate ?? '');
  readonly endDate = linkedSignal(() => this.cohort().endDate ?? '');
  readonly opens = linkedSignal(() => this.settings().enrollmentStartDate ?? '');
  readonly closes = linkedSignal(() => this.settings().enrollmentDeadline ?? '');
  readonly capacity = linkedSignal(() => String(this.settings().maxStudents ?? ''));

  readonly saving = signal(false);
  readonly saved = signal(false);
  readonly error = signal('');

  /** A field left empty is not sent: the monolith keeps what it had. */
  save(event: Event): void {
    event.preventDefault();
    if (this.saving() || this.readOnly()) return;
    this.saving.set(true);
    this.saved.set(false);
    this.error.set('');
    this.service
      .updateCohortConfiguration(this.cohort().id, {
        startDate: this.startDate() || undefined,
        endDate: this.endDate() || undefined,
        settings: {
          displayName: this.name().trim() || undefined,
          enrollmentStartDate: this.opens() || undefined,
          enrollmentDeadline: this.closes() || undefined,
          maxStudents: this.capacity() ? Number(this.capacity()) : undefined,
        },
      })
      .pipe(finalize(() => this.saving.set(false)))
      .subscribe({
        next: () => {
          this.saved.set(true);
          this.facade.reload();
          this.changed.emit();
        },
        error: (error: unknown) => this.error.set(problemText(error, this.i18n)),
      });
  }
}
