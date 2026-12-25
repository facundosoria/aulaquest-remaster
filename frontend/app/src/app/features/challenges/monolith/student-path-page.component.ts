import { ChangeDetectionStrategy, Component, OnInit, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { GenericButtonStyle, GenericCallout } from '@2026-p4-fe/ui';

import { I18nPort, TPipe } from '../../../core/i18n';
import { CourseTabHeaderComponent } from '../../../shared/ui/course-tab-header/course-tab-header.component';
import {
  MonolithChallengesApi,
  PathNode,
  StudentPath,
  problemText,
} from './monolith-challenges.api';

const STATES: Record<string, string> = {
  PASSED: 'challenges.monolith.state.passed',
  AVAILABLE: 'challenges.monolith.state.available',
  LOCKED: 'challenges.monolith.state.locked',
  CLOSED: 'challenges.monolith.state.closed',
  NOT_YET_OPEN: 'challenges.monolith.state.notYetOpen',
  UNAVAILABLE: 'challenges.monolith.state.unavailable',
};

/** The student's path as a list: the 3D worlds need biomes and a graph the monolith does not have. */
@Component({
  selector: 'app-monolith-student-path-page',
  imports: [RouterLink, CourseTabHeaderComponent, GenericButtonStyle, GenericCallout, TPipe],
  template: `
    <app-course-tab-header
      [heading]="'challenges.monolith.path.title' | t"
      [description]="'challenges.monolith.student.description' | t"
    />
    <nav class="links" [aria-label]="'challenges.monolith.student.course' | t">
      <a genericButton variant="ghost" size="sm" [routerLink]="['/courses', id(), 'general']">
        {{ 'challenges.monolith.backToCourse' | t }}
      </a>
    </nav>

    @if (error()) {
      <generic-callout tone="danger" [live]="true" [title]="'challenges.monolith.failed' | t">
        <p>{{ error() }}</p>
      </generic-callout>
    }

    @if (path(); as path) {
      <p>
        {{
          'challenges.monolith.student.level' | t: { level: path.level.level, xp: path.xp.total }
        }}
      </p>
      @for (section of path.sections; track section.id) {
        <section class="card">
          <h2>{{ section.name }}</h2>
          <ul>
            @for (node of section.nodes; track node.id) {
              <li class="row">
                <span>{{ node.title }}</span>
                <span class="actions">
                  <span class="quiet">{{ stateOf(node) | t }}</span>
                  @if (node.resourceUrl) {
                    <a
                      genericButton
                      variant="secondary"
                      size="sm"
                      target="_blank"
                      rel="noopener noreferrer"
                      [href]="node.resourceUrl"
                    >
                      {{ 'challenges.monolith.student.openLink' | t }}
                    </a>
                  }
                  @if (
                    node.challengeId && (node.state === 'AVAILABLE' || node.state === 'PASSED')
                  ) {
                    <a
                      genericButton
                      [variant]="node.state === 'PASSED' ? 'secondary' : 'primary'"
                      size="sm"
                      [routerLink]="['/courses', id(), 'challenges', node.challengeId, 'intro']"
                      [queryParams]="{
                        nodeId: node.id,
                        nodeType: 'theoretical-challenge',
                        sectionId: section.id,
                      }"
                    >
                      {{ 'challenges.monolith.student.seeChallenge' | t }}
                    </a>
                  }
                </span>
                @if (node.description) {
                  <p class="reading">{{ node.description }}</p>
                }
              </li>
            }
          </ul>
        </section>
      } @empty {
        <p class="quiet">{{ 'challenges.monolith.path.noSections' | t }}</p>
      }
    }
  `,
  styleUrl: './monolith-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StudentPathPageComponent implements OnInit {
  private readonly api = inject(MonolithChallengesApi);
  private readonly i18n = inject(I18nPort);

  /** The cohort, as `play/:id` names it. */
  readonly id = input.required<string>();

  readonly path = signal<StudentPath | null>(null);
  readonly error = signal('');

  ngOnInit(): void {
    this.api.myPath(this.id()).subscribe({
      next: path => this.path.set(path),
      error: (e: unknown) => this.error.set(problemText(e, this.i18n)),
    });
  }

  stateOf(node: PathNode): string {
    // The monolith keeps no record of what was read: a reading is open, never completed.
    if (node.type === 'CONTENT' && node.state === 'AVAILABLE')
      return 'challenges.monolith.state.toRead';
    return STATES[node.state ?? ''] ?? '';
  }
}
