import { ChangeDetectionStrategy, Component, OnInit, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import {
  GenericButton,
  GenericButtonStyle,
  GenericCallout,
  GenericCheckbox,
  GenericInput,
  GenericSelect,
} from '@2026-p4-fe/ui';

import { CourseTabHeaderComponent } from '../../../shared/ui/course-tab-header/course-tab-header.component';
import { Challenge, MonolithChallengesApi, Question, problemText } from './monolith-challenges.api';

const STATUS: Record<Challenge['status'], string> = {
  DRAFT: 'Borrador',
  PUBLISHED: 'Publicado',
  ARCHIVED: 'Archivado',
};

const DIFFICULTIES = [
  { value: 'BASIC', label: 'Baja' },
  { value: 'MEDIUM', label: 'Media' },
  { value: 'ADVANCED', label: 'Alta' },
];

/** Splits 100 points among the questions, in cents, so that they add up exactly. */
function shareOut(questionIds: string[]): Record<string, string> {
  const each = Math.floor(10000 / questionIds.length);
  const left = 10000 - each * questionIds.length;
  return Object.fromEntries(
    questionIds.map((id, index) => [id, String((each + (index < left ? 1 : 0)) / 100)]),
  );
}

/** Create, compose and publish the theoretical challenges of a course (monolith mode only). */
@Component({
  selector: 'app-monolith-challenges-admin-page',
  imports: [
    RouterLink,
    CourseTabHeaderComponent,
    GenericButton,
    GenericButtonStyle,
    GenericCallout,
    GenericCheckbox,
    GenericInput,
    GenericSelect,
  ],
  template: `
    <app-course-tab-header
      heading="Desafíos"
      description="Creá un desafío teórico, elegí sus preguntas del banco y publicalo."
    />
    <nav class="links" aria-label="Autoría">
      <a
        genericButton
        variant="ghost"
        size="sm"
        [routerLink]="['/courses', cohortId(), 'question-bank']"
      >
        Banco de preguntas
      </a>
      <a
        genericButton
        variant="ghost"
        size="sm"
        [routerLink]="['/roadmap/teacher/course', cohortId(), 'map']"
      >
        Camino del curso
      </a>
    </nav>

    @if (error()) {
      <generic-callout tone="danger" [live]="true" title="No se pudo">
        <p>{{ error() }}</p>
      </generic-callout>
    }
    @if (notice()) {
      <generic-callout tone="success" [live]="true" [title]="notice()" />
    }

    <section class="card">
      <h2>Nuevo desafío teórico</h2>
      <div class="fields">
        <generic-input label="Título" [maxlength]="200" [(value)]="title" />
        <generic-select label="Dificultad" [options]="difficulties" [(value)]="difficulty" />
        <generic-input label="Aprueba con (%)" type="number" [(value)]="threshold" />
        <generic-input
          label="Reintentos sin poner una vida (vacío: 0)"
          type="number"
          [(value)]="retries"
        />
        <generic-input label="Monedas" type="number" [(value)]="coins" />
        <generic-input label="XP" type="number" [(value)]="xp" />
        <generic-input
          label="Tiempo límite en minutos (opcional)"
          type="number"
          [(value)]="minutes"
        />
      </div>
      <generic-checkbox label="Obligatorio para aprobar la materia" [(checked)]="mandatory" />
      <div class="actions">
        <generic-button variant="primary" [disabled]="busy()" (click)="create()">
          Crear desafío
        </generic-button>
      </div>
    </section>

    <ul>
      @for (challenge of challenges(); track challenge.id) {
        <li class="card">
          <div class="row">
            <div>
              <h3>{{ challenge.title }}</h3>
              <p class="quiet">
                {{ statusOf(challenge) }} · aprueba con {{ challenge.approvalThreshold }}%
              </p>
            </div>
            @if (challenge.status === 'DRAFT') {
              <div class="actions">
                <generic-button variant="secondary" size="sm" (click)="open(challenge)">
                  Elegir preguntas
                </generic-button>
                <generic-button
                  variant="primary"
                  size="sm"
                  [disabled]="busy()"
                  (click)="publish(challenge)"
                >
                  Publicar
                </generic-button>
              </div>
            } @else {
              <a
                genericButton
                variant="secondary"
                size="sm"
                [routerLink]="['/courses', cohortId(), 'grades', 'corrections']"
                [queryParams]="{ content: challenge.id }"
              >
                Corregir
              </a>
            }
          </div>
          @if (composing() === challenge.id) {
            @if (questions().length === 0) {
              <p>El banco está vacío: cargá preguntas primero.</p>
            }
            <ul>
              @for (question of questions(); track question.id) {
                <li class="row">
                  <generic-checkbox
                    [label]="question.statement"
                    [checked]="points()[question.id] !== undefined"
                    (checkedChange)="toggle(question.id, $event)"
                  />
                  @if (points()[question.id] !== undefined) {
                    <generic-input
                      label="Puntos"
                      type="number"
                      [value]="points()[question.id]"
                      (valueChange)="setPoints(question.id, $event)"
                    />
                  }
                </li>
              }
            </ul>
            <p class="quiet">Total: {{ total() }} puntos</p>
            @if (totalProblem(); as problem) {
              <generic-callout tone="warning" [live]="true" [title]="problem" />
            }
            <div class="actions">
              <generic-button
                variant="primary"
                size="sm"
                [disabled]="busy() || totalProblem() !== ''"
                (click)="save(challenge)"
              >
                Guardar preguntas
              </generic-button>
              <generic-button variant="quiet" size="sm" (click)="composing.set(null)">
                Cerrar
              </generic-button>
            </div>
          }
        </li>
      } @empty {
        <li class="quiet">Todavía no hay desafíos en este curso.</li>
      }
    </ul>
  `,
  styleUrl: './monolith-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ChallengesAdminPageComponent implements OnInit {
  private readonly api = inject(MonolithChallengesApi);

  readonly cohortId = input.required<string>();

  readonly challenges = signal<Challenge[]>([]);
  readonly questions = signal<Question[]>([]);
  readonly composing = signal<string | null>(null);
  readonly points = signal<Record<string, string>>({});
  readonly error = signal('');
  readonly notice = signal('');
  readonly busy = signal(false);

  readonly title = signal('');
  readonly difficulty = signal('MEDIUM');
  readonly threshold = signal('60');
  readonly retries = signal('');
  readonly coins = signal('100');
  readonly xp = signal('100');
  readonly minutes = signal('');
  readonly mandatory = signal(true);

  readonly difficulties = DIFFICULTIES;

  ngOnInit(): void {
    this.load();
  }

  statusOf(challenge: Challenge): string {
    return STATUS[challenge.status];
  }

  total(): number {
    const sum = Object.values(this.points()).reduce((all, value) => all + (Number(value) || 0), 0);
    return Math.round(sum * 100) / 100;
  }

  /** Why the selection cannot be saved, in words; empty when it adds up. */
  totalProblem(): string {
    const count = Object.keys(this.points()).length;
    if (count === 0) return 'Elegí al menos una pregunta.';
    // The same leeway as the monolith: 0.005 per question, up to 0.05.
    const leeway = Math.min(count * 0.005, 0.05);
    return Math.abs(this.total() - 100) > leeway + 1e-9
      ? `Los puntos tienen que sumar 100; ahora suman ${this.total()}.`
      : '';
  }

  create(): void {
    const number = (text: string) => (text.trim() === '' ? undefined : Number(text));
    this.run(
      this.api.createChallenge(this.cohortId(), {
        kind: 'THEORETICAL',
        title: this.title(),
        difficulty: this.difficulty(),
        mandatory: this.mandatory(),
        approvalThreshold: number(this.threshold()),
        retries: number(this.retries()),
        coins: number(this.coins()),
        xp: number(this.xp()),
        timeLimitMinutes: number(this.minutes()),
      }),
      'Desafío creado. Ahora elegí sus preguntas.',
      created => {
        this.title.set('');
        this.load();
        this.open(created as Challenge, true);
      },
    );
  }

  /** `fresh`: just created, so there is no composition to ask for. */
  open(challenge: Challenge, fresh = false): void {
    this.error.set('');
    this.composing.set(challenge.id);
    this.points.set({});
    this.api.questions(this.cohortId()).subscribe({
      next: found => this.questions.set(found),
      error: (e: unknown) => this.error.set(problemText(e)),
    });
    if (fresh) return;
    this.api.composition(challenge.id).subscribe({
      next: composition =>
        this.points.set(
          Object.fromEntries(composition.entries.map(e => [e.questionId, String(e.points)])),
        ),
      // A challenge without questions has no composition yet.
      error: () => this.points.set({}),
    });
  }

  toggle(questionId: string, checked: boolean): void {
    this.points.update(all => {
      const next = { ...all };
      if (checked) next[questionId] = '';
      else delete next[questionId];
      return shareOut(Object.keys(next));
    });
  }

  setPoints(questionId: string, value: string): void {
    this.points.update(all => ({ ...all, [questionId]: value }));
  }

  save(challenge: Challenge): void {
    const entries = Object.entries(this.points()).map(([questionId, value]) => ({
      questionId,
      points: Number(value),
    }));
    this.run(this.api.compose(challenge.id, entries), 'Preguntas guardadas.', () =>
      this.composing.set(null),
    );
  }

  publish(challenge: Challenge): void {
    this.run(this.api.publish(challenge.id), 'Desafío publicado.', () => {
      this.composing.set(null);
      this.load();
    });
  }

  private load(): void {
    this.api.challenges(this.cohortId()).subscribe({
      next: found => this.challenges.set(found),
      error: (e: unknown) => this.error.set(problemText(e)),
    });
  }

  private run(call: Observable<unknown>, done: string, then: (value: unknown) => void): void {
    this.busy.set(true);
    this.error.set('');
    this.notice.set('');
    call.subscribe({
      next: value => {
        this.busy.set(false);
        this.notice.set(done);
        then(value);
      },
      error: (e: unknown) => {
        this.busy.set(false);
        this.error.set(problemText(e));
      },
    });
  }
}
