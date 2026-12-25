import { ChangeDetectionStrategy, Component, OnInit, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { GenericButtonStyle, GenericCallout } from '@2026-p4-fe/ui';

import { CourseTabHeaderComponent } from '../../../shared/ui/course-tab-header/course-tab-header.component';
import {
  MonolithChallengesApi,
  PathNode,
  StudentPath,
  problemText,
} from './monolith-challenges.api';

const STATES: Record<string, string> = {
  PASSED: 'Aprobado',
  AVAILABLE: 'Disponible',
  LOCKED: 'Bloqueado',
  CLOSED: 'Cerrado',
  NOT_YET_OPEN: 'Todavía no abre',
  UNAVAILABLE: 'No disponible',
};

/** The student's path as a list: the 3D worlds need biomes and a graph the monolith does not have. */
@Component({
  selector: 'app-monolith-student-path-page',
  imports: [RouterLink, CourseTabHeaderComponent, GenericButtonStyle, GenericCallout],
  template: `
    <app-course-tab-header
      heading="Camino del curso"
      description="Tu recorrido y lo que ya podés rendir."
    />
    <nav class="links" aria-label="Curso">
      <a genericButton variant="ghost" size="sm" [routerLink]="['/courses', id(), 'general']">
        Volver al curso
      </a>
    </nav>

    @if (error()) {
      <generic-callout tone="danger" [live]="true" title="No se pudo">
        <p>{{ error() }}</p>
      </generic-callout>
    }

    @if (path(); as path) {
      <p>Nivel {{ path.level.level }} · {{ path.xp.total }} XP</p>
      @for (section of path.sections; track section.id) {
        <section class="card">
          <h2>{{ section.name }}</h2>
          <ul>
            @for (node of section.nodes; track node.id) {
              <li class="row">
                <span>{{ node.title }}</span>
                <span class="actions">
                  <span class="quiet">{{ stateOf(node) }}</span>
                  @if (node.resourceUrl) {
                    <a
                      genericButton
                      variant="secondary"
                      size="sm"
                      target="_blank"
                      rel="noopener noreferrer"
                      [href]="node.resourceUrl"
                    >
                      Abrir enlace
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
                      Ver desafío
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
        <p class="quiet">El camino todavía no tiene secciones.</p>
      }
    }
  `,
  styleUrl: './monolith-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StudentPathPageComponent implements OnInit {
  private readonly api = inject(MonolithChallengesApi);

  /** The cohort, as `play/:id` names it. */
  readonly id = input.required<string>();

  readonly path = signal<StudentPath | null>(null);
  readonly error = signal('');

  ngOnInit(): void {
    this.api.myPath(this.id()).subscribe({
      next: path => this.path.set(path),
      error: (e: unknown) => this.error.set(problemText(e)),
    });
  }

  stateOf(node: PathNode): string {
    // The monolith keeps no record of what was read: a reading is open, never completed.
    if (node.type === 'CONTENT' && node.state === 'AVAILABLE') return 'Para leer';
    return STATES[node.state ?? ''] ?? '';
  }
}
