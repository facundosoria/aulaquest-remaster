import {
  ChangeDetectionStrategy,
  Component,
  OnInit,
  computed,
  inject,
  input,
  signal,
} from '@angular/core';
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

import { I18nPort, TPipe } from '../../../core/i18n';
import { CourseTabHeaderComponent } from '../../../shared/ui/course-tab-header/course-tab-header.component';
import { Challenge, MonolithChallengesApi, Question, problemText } from './monolith-challenges.api';

const STATUS: Record<Challenge['status'], string> = {
  DRAFT: 'challenges.monolith.status.draft',
  PUBLISHED: 'challenges.monolith.status.published',
  ARCHIVED: 'challenges.monolith.status.archived',
};

const DIFFICULTIES = [
  { value: 'BASIC', label: 'challenges.monolith.difficulty.basic' },
  { value: 'MEDIUM', label: 'challenges.monolith.difficulty.medium' },
  { value: 'ADVANCED', label: 'challenges.monolith.difficulty.advanced' },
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
    TPipe,
  ],
  template: `
    <app-course-tab-header
      [heading]="'challenges.monolith.admin.title' | t"
      [description]="'challenges.monolith.admin.description' | t"
    />
    <nav class="links" [aria-label]="'challenges.monolith.authoring' | t">
      <a
        genericButton
        variant="ghost"
        size="sm"
        [routerLink]="['/courses', cohortId(), 'question-bank']"
      >
        {{ 'challenges.monolith.questionBank' | t }}
      </a>
      <a
        genericButton
        variant="ghost"
        size="sm"
        [routerLink]="['/roadmap/teacher/course', cohortId(), 'map']"
      >
        {{ 'challenges.monolith.path.title' | t }}
      </a>
    </nav>

    @if (error()) {
      <generic-callout tone="danger" [live]="true" [title]="'challenges.monolith.failed' | t">
        <p>{{ error() }}</p>
      </generic-callout>
    }
    @if (notice()) {
      <generic-callout tone="success" [live]="true" [title]="notice()" />
    }

    <section class="card">
      <h2>{{ 'challenges.monolith.admin.new' | t }}</h2>
      <div class="fields">
        <generic-input
          [label]="'challenges.monolith.admin.name' | t"
          [maxlength]="200"
          [(value)]="title"
        />
        <generic-select
          [label]="'challenges.monolith.admin.level' | t"
          [options]="difficulties()"
          [(value)]="difficulty"
        />
        <generic-input
          [label]="'challenges.monolith.admin.threshold' | t"
          type="number"
          [(value)]="threshold"
        />
        <generic-input
          [label]="'challenges.monolith.admin.retries' | t"
          type="number"
          [(value)]="retries"
        />
        <generic-input
          [label]="'challenges.monolith.admin.coins' | t"
          type="number"
          [(value)]="coins"
        />
        <generic-input label="XP" type="number" [(value)]="xp" />
        <generic-input
          [label]="'challenges.monolith.admin.minutes' | t"
          type="number"
          [(value)]="minutes"
        />
      </div>
      <generic-checkbox
        [label]="'challenges.monolith.admin.mandatory' | t"
        [(checked)]="mandatory"
      />
      <div class="actions">
        <generic-button variant="primary" [disabled]="busy()" (click)="create()">
          {{ 'challenges.monolith.admin.create' | t }}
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
                {{ statusOf(challenge) | t }} ·
                {{
                  'challenges.monolith.admin.passesWith'
                    | t: { threshold: challenge.approvalThreshold }
                }}
              </p>
            </div>
            @if (challenge.status === 'DRAFT') {
              <div class="actions">
                <generic-button variant="secondary" size="sm" (click)="open(challenge)">
                  {{ 'challenges.monolith.admin.choose' | t }}
                </generic-button>
                <generic-button
                  variant="primary"
                  size="sm"
                  [disabled]="busy()"
                  (click)="publish(challenge)"
                >
                  {{ 'challenges.monolith.admin.publish' | t }}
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
                {{ 'challenges.monolith.admin.grade' | t }}
              </a>
            }
          </div>
          @if (composing() === challenge.id) {
            @if (questions().length === 0) {
              <p>{{ 'challenges.monolith.admin.emptyBank' | t }}</p>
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
                      [label]="'challenges.monolith.admin.points' | t"
                      type="number"
                      [value]="points()[question.id]"
                      (valueChange)="setPoints(question.id, $event)"
                    />
                  }
                </li>
              }
            </ul>
            <p class="quiet">{{ 'challenges.monolith.admin.total' | t: { total: total() } }}</p>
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
                {{ 'challenges.monolith.admin.save' | t }}
              </generic-button>
              <generic-button variant="quiet" size="sm" (click)="composing.set(null)">
                {{ 'challenges.monolith.admin.close' | t }}
              </generic-button>
            </div>
          }
        </li>
      } @empty {
        <li class="quiet">{{ 'challenges.monolith.admin.empty' | t }}</li>
      }
    </ul>
  `,
  styleUrl: './monolith-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class ChallengesAdminPageComponent implements OnInit {
  private readonly api = inject(MonolithChallengesApi);
  private readonly i18n = inject(I18nPort);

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

  readonly difficulties = computed(() =>
    DIFFICULTIES.map(d => ({ value: d.value, label: this.i18n.t(d.label) })),
  );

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
    if (count === 0) return this.i18n.t('challenges.monolith.admin.chooseOne');
    // The same leeway as the monolith: 0.005 per question, up to 0.05.
    const leeway = Math.min(count * 0.005, 0.05);
    return Math.abs(this.total() - 100) > leeway + 1e-9
      ? this.i18n.t('challenges.monolith.admin.mustAddUp', { total: this.total() })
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
      'challenges.monolith.admin.created',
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
      error: (e: unknown) => this.error.set(problemText(e, this.i18n)),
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
    this.run(this.api.compose(challenge.id, entries), 'challenges.monolith.admin.saved', () =>
      this.composing.set(null),
    );
  }

  publish(challenge: Challenge): void {
    this.run(this.api.publish(challenge.id), 'challenges.monolith.admin.published', () => {
      this.composing.set(null);
      this.load();
    });
  }

  private load(): void {
    this.api.challenges(this.cohortId()).subscribe({
      next: found => this.challenges.set(found),
      error: (e: unknown) => this.error.set(problemText(e, this.i18n)),
    });
  }

  private run(call: Observable<unknown>, done: string, then: (value: unknown) => void): void {
    this.busy.set(true);
    this.error.set('');
    this.notice.set('');
    call.subscribe({
      next: value => {
        this.busy.set(false);
        this.notice.set(this.i18n.t(done));
        then(value);
      },
      error: (e: unknown) => {
        this.busy.set(false);
        this.error.set(problemText(e, this.i18n));
      },
    });
  }
}
