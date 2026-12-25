import { HttpClient } from '@angular/common/http';
import {
  ChangeDetectionStrategy,
  Component,
  inject,
  input,
  signal,
  viewChild,
} from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';

import { TPipe } from '../../../core/i18n';
import { skipErrorToast } from '../../../core/interceptors/auth.interceptor';
import { refusalOf } from '../../../core/monolith/refusal';
import { routeCohort } from '../../marketplace/monolith/route-cohort';
import { FinalStatusSectionComponent } from '../pages/final-status-section/final-status-section.component';

interface Cell {
  challengeId: string;
  status: string;
  countedScore: number | null;
  attemptId: string | null;
  gradingPending: boolean;
}

interface Row {
  accountId: string;
  firstNames: string;
  lastNames: string;
  studentNumber: string | null;
  finalScore: number | null;
  finalGradeStatus: string;
  finalStatus: string | null;
  cells: Cell[];
}

interface Sheet {
  challenges: { id: string; title: string }[];
  students: { items: Row[]; page: number; size: number; totalItems: number };
}

const PAGE_SIZE = 50;

/** Gradesheet of a cohort on the monolith: one call brings columns, students and final grade. */
@Component({
  selector: 'app-monolith-grades-page',
  imports: [FinalStatusSectionComponent, RouterLink, TPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../../marketplace/monolith/monolith-market.css',
  template: `
    <h2>{{ 'courses.monolith.grades' | t }}</h2>
    <app-final-status-section
      [openOnArrival]="finalStatus() === 'open'"
      (saved)="load(sheet()?.students?.page ?? 0)"
    />
    @if (error(); as message) {
      <p class="error" role="alert">{{ message }}</p>
    }
    @if (sheet(); as s) {
      @if (s.students.items.length) {
        <div class="scroll">
          <table>
            <thead>
              <tr>
                <th>{{ 'courses.monolith.student' | t }}</th>
                @for (challenge of s.challenges; track challenge.id) {
                  <th>{{ challenge.title }}</th>
                }
                <th>{{ 'courses.monolith.final' | t }}</th>
                <th>{{ 'courses.monolith.situation' | t }}</th>
              </tr>
            </thead>
            <tbody>
              @for (row of s.students.items; track row.accountId) {
                <tr>
                  <td>{{ row.lastNames }}, {{ row.firstNames }}</td>
                  @for (cell of row.cells; track cell.challengeId) {
                    <td>
                      @if (cell.attemptId) {
                        <a
                          [routerLink]="[
                            '/challenges/theoretical/teacher/attempts',
                            cell.attemptId,
                          ]"
                          [queryParams]="{
                            cohortId,
                            challengeId: cell.challengeId,
                            studentId: row.accountId,
                          }"
                          [state]="{ studentName: row.firstNames + ' ' + row.lastNames }"
                        >
                          {{ cell.countedScore ?? ('courses.monolith.cell.' + cell.status | t) }}
                        </a>
                      } @else {
                        <span class="muted">{{ 'courses.monolith.cell.' + cell.status | t }}</span>
                      }
                      @if (cell.gradingPending) {
                        <span>({{ 'courses.monolith.pending' | t }})</span>
                      }
                    </td>
                  }
                  <td class="price">{{ row.finalScore ?? '-' }}</td>
                  <td>
                    {{ 'courses.monolith.grade.' + row.finalGradeStatus | t }}
                    @if (row.finalStatus) {
                      · {{ 'courses.monolith.final_status.' + row.finalStatus | t }}
                    }
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
        @if (s.students.totalItems > s.students.size) {
          <div class="actions">
            <button
              type="button"
              class="tpi-btn tpi-btn-ghost"
              [disabled]="s.students.page === 0"
              (click)="load(s.students.page - 1)"
            >
              {{ 'courses.monolith.previous' | t }}
            </button>
            <button
              type="button"
              class="tpi-btn tpi-btn-ghost"
              [disabled]="(s.students.page + 1) * s.students.size >= s.students.totalItems"
              (click)="load(s.students.page + 1)"
            >
              {{ 'courses.monolith.next' | t }}
            </button>
          </div>
        }
      } @else {
        <p class="muted">{{ 'courses.monolith.noStudents' | t }}</p>
      }
    }
  `,
  styles: `
    .scroll {
      overflow-x: auto;
    }
  `,
})
export class MonolithGradesPageComponent {
  private readonly http = inject(HttpClient);
  protected readonly cohortId = routeCohort(inject(ActivatedRoute));

  protected readonly sheet = signal<Sheet | null>(null);
  protected readonly error = signal<string | null>(null);

  /** `?finalStatus=open` opens the final academic status panel (link from the archive). */
  readonly finalStatus = input<string>();
  private readonly finalStatusSection = viewChild(FinalStatusSectionComponent);

  constructor() {
    this.load(0);
  }

  /** Asks before leaving with final statuses picked and not saved (the route holds the navigation). */
  canLeave(): boolean | Promise<boolean> {
    return this.finalStatusSection()?.confirmLeave() ?? true;
  }

  protected load(page: number): void {
    this.http
      .get<Sheet>(`/api/v1/challenges/cohorts/${this.cohortId}/grades`, {
        params: { page, size: PAGE_SIZE },
        context: skipErrorToast(),
      })
      .subscribe({
        next: sheet => this.sheet.set(sheet),
        error: error => this.error.set(refusalOf(error)),
      });
  }
}
