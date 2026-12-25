import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { ActivatedRoute, RouterLink } from '@angular/router';

import { TPipe } from '../../../core/i18n';
import { skipErrorToast } from '../../../core/interceptors/auth.interceptor';
import { refusalOf } from '../../../core/monolith/refusal';
import { routeCohort } from '../../marketplace/monolith/route-cohort';

interface Node {
  id: string;
  title: string;
  challengeId: string | null;
  state: string;
}

interface Roadmap {
  xp: { total: number };
  level: {
    level: number;
    nextLevelXp: number | null;
    xpToNextLevel: number | null;
    maxLevel: boolean;
  };
  sections: { id: string; name: string; nodes: Node[] }[];
}

interface OwnGrade {
  finalScore: number | null;
  finalGradeStatus: string;
  finalStatus: string | null;
}

interface Result {
  challengeId: string;
  status: 'IN_PROGRESS' | 'PASSED' | 'FAILED';
  attempts: number;
  countedScore: number | null;
}

/**
 * "Mi progreso" on the monolith: level and XP, the map of the course and the results of the
 * challenges. It has no XP history, streaks, ranking or attendance.
 */
@Component({
  selector: 'app-monolith-progress-page',
  imports: [RouterLink, TPipe],
  changeDetection: ChangeDetectionStrategy.OnPush,
  styleUrl: '../../marketplace/monolith/monolith-market.css',
  template: `
    <h2>{{ 'dashboard.monolith.progress' | t }}</h2>
    @if (error(); as message) {
      <p class="error" role="alert">{{ message }}</p>
    }
    @if (roadmap(); as r) {
      <p class="price" data-testid="progress-level">
        {{ 'dashboard.monolith.level' | t: { level: r.level.level, xp: r.xp.total } }}
      </p>
      @if (!r.level.maxLevel && r.level.nextLevelXp !== null) {
        <progress
          [value]="r.xp.total"
          [max]="r.level.nextLevelXp"
          [attr.aria-label]="'dashboard.monolith.toNext' | t: { xp: r.level.xpToNextLevel ?? 0 }"
        ></progress>
        <p class="muted">
          {{ 'dashboard.monolith.toNext' | t: { xp: r.level.xpToNextLevel ?? 0 } }}
        </p>
      }
      @if (nodes().length) {
        <h3>
          {{ 'dashboard.monolith.map' | t: { done: passed(), total: nodes().length } }}
        </h3>
        <table>
          <tbody>
            @for (node of nodes(); track node.id) {
              <tr>
                <td>{{ node.title }}</td>
                <td>{{ 'dashboard.monolith.state.' + node.state | t }}</td>
              </tr>
            }
          </tbody>
        </table>
      }
    }
    @if (grade(); as g) {
      <p class="price" data-testid="final-grade">
        {{ 'dashboard.monolith.final' | t }}: {{ g.finalScore ?? '-' }} ·
        {{ 'dashboard.monolith.grade.' + g.finalGradeStatus | t }}
        @if (g.finalStatus) {
          · {{ 'dashboard.monolith.final_status.' + g.finalStatus | t }}
        }
      </p>
    }
    <h3>{{ 'dashboard.monolith.results' | t }}</h3>
    @if (results().length) {
      <table>
        <tbody>
          @for (result of results(); track result.challengeId) {
            <tr>
              <td>
                <a [routerLink]="['/courses', cohortId, 'challenges', result.challengeId, 'intro']">
                  {{ title(result.challengeId) }}
                </a>
              </td>
              <td>{{ 'dashboard.monolith.status.' + result.status | t }}</td>
              <td>{{ 'dashboard.monolith.attempts' | t: { count: result.attempts } }}</td>
              <td>{{ result.countedScore }}</td>
            </tr>
          }
        </tbody>
      </table>
    } @else {
      <p class="muted">{{ 'dashboard.monolith.noResults' | t }}</p>
    }
  `,
})
export class MonolithProgressPageComponent {
  private readonly http = inject(HttpClient);
  protected readonly cohortId = routeCohort(inject(ActivatedRoute));

  protected readonly roadmap = signal<Roadmap | null>(null);
  protected readonly results = signal<Result[]>([]);
  protected readonly titles = signal(new Map<string, string>());
  protected readonly error = signal<string | null>(null);
  protected readonly grade = signal<OwnGrade | null>(null);

  protected readonly nodes = computed(
    () => this.roadmap()?.sections.flatMap(section => section.nodes) ?? [],
  );
  protected readonly passed = computed(
    () => this.nodes().filter(node => node.state === 'PASSED').length,
  );

  constructor() {
    const quiet = { context: skipErrorToast() };
    const failed = (error: unknown) => this.error.set(refusalOf(error));
    const course = this.cohortId;
    this.http
      .get<Roadmap>(`/api/v1/roadmap/cohorts/${course}/roadmap/me`, quiet)
      .subscribe({ next: roadmap => this.roadmap.set(roadmap), error: failed });
    this.http
      .get<Result[]>(`/api/v1/challenges/cohorts/${course}/results/me`, quiet)
      .subscribe({ next: results => this.results.set(results), error: failed });
    this.http
      .get<OwnGrade>(`/api/v1/challenges/cohorts/${course}/grades/me`, quiet)
      .subscribe({ next: grade => this.grade.set(grade), error: failed });
    this.http
      .get<{ items: { id: string; title: string }[] }>(
        `/api/v1/challenges/cohorts/${course}/challenges`,
        { ...quiet, params: { size: 100 } },
      )
      .subscribe({
        next: page => this.titles.set(new Map(page.items.map(c => [c.id, c.title]))),
        error: failed,
      });
  }

  protected title(challengeId: string): string {
    return this.titles().get(challengeId) ?? challengeId;
  }
}
