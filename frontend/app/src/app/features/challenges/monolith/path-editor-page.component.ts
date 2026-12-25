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
import {
  GenericButton,
  GenericButtonStyle,
  GenericCallout,
  GenericCheckbox,
  GenericInput,
  GenericSelect,
  GenericTextarea,
} from '@2026-p4-fe/ui';
import { Observable } from 'rxjs';

import { I18nPort, TPipe } from '../../../core/i18n';
import { CourseTabHeaderComponent } from '../../../shared/ui/course-tab-header/course-tab-header.component';
import {
  Challenge,
  MonolithChallengesApi,
  PathNode,
  PathSection,
  problemText,
} from './monolith-challenges.api';

const KINDS = [
  { value: 'CHALLENGE', label: 'challenges.monolith.challenge' },
  { value: 'CONTENT', label: 'challenges.monolith.path.readingKind' },
];

/** The course path as a list of sections and nodes (monolith mode only). */
@Component({
  selector: 'app-monolith-path-editor-page',
  imports: [
    RouterLink,
    CourseTabHeaderComponent,
    GenericButton,
    GenericButtonStyle,
    GenericCallout,
    GenericCheckbox,
    GenericInput,
    GenericTextarea,
    GenericSelect,
    TPipe,
  ],
  template: `
    <app-course-tab-header
      [heading]="'challenges.monolith.path.title' | t"
      [description]="'challenges.monolith.path.description' | t"
    />
    <nav class="links" [aria-label]="'challenges.monolith.authoring' | t">
      <a genericButton variant="ghost" size="sm" [routerLink]="['/courses', id(), 'general']">
        {{ 'challenges.monolith.backToCourse' | t }}
      </a>
      <a genericButton variant="ghost" size="sm" [routerLink]="['/courses', id(), 'question-bank']">
        {{ 'challenges.monolith.questionBank' | t }}
      </a>
      <a
        genericButton
        variant="ghost"
        size="sm"
        [routerLink]="['/courses', id(), 'challenges-admin']"
      >
        {{ 'challenges.monolith.admin.title' | t }}
      </a>
    </nav>

    @if (error()) {
      <generic-callout tone="danger" [live]="true" [title]="'challenges.monolith.failed' | t">
        <p>{{ error() }}</p>
      </generic-callout>
    }

    @for (section of sections(); track section.id) {
      <section class="card">
        <h2>{{ section.name }}</h2>
        <ul>
          @for (node of section.nodes; track node.id; let n = $index) {
            <li class="row">
              <span>{{ n + 1 }}. {{ node.title }}</span>
              <span class="quiet">
                {{
                  (node.type === 'CHALLENGE'
                    ? 'challenges.monolith.challenge'
                    : 'challenges.monolith.path.content'
                  ) | t
                }}
              </span>
            </li>
          } @empty {
            <li class="quiet">{{ 'challenges.monolith.path.noNodes' | t }}</li>
          }
        </ul>
        @if (adding() === section.id) {
          <div class="fields">
            <generic-select
              [label]="'challenges.monolith.path.nodeKind' | t"
              [options]="kinds()"
              [(value)]="kind"
            />
            @if (kind() === 'CHALLENGE') {
              <generic-select
                [label]="'challenges.monolith.challenge' | t"
                [placeholder]="'challenges.monolith.path.pickChallenge' | t"
                [options]="challengeOptions()"
                [(value)]="challengeId"
              />
            }
            <generic-input
              [label]="'challenges.monolith.path.nodeName' | t"
              [maxlength]="80"
              [(value)]="title"
            />
            @if (kind() === 'CONTENT') {
              <generic-input
                [label]="'challenges.monolith.path.link' | t"
                [maxlength]="2000"
                [(value)]="resourceUrl"
              />
            }
          </div>
          @if (kind() === 'CONTENT') {
            <generic-textarea
              [label]="'challenges.monolith.path.whatToRead' | t"
              [maxLength]="2000"
              [value]="description()"
              (valueChange)="description.set($event)"
            />
          }
          <!-- Only a challenge can be completed, so only after one can a node be held back. -->
          @if (afterChallenge(section)) {
            <generic-checkbox
              [label]="'challenges.monolith.path.afterPrevious' | t"
              [(checked)]="afterPrevious"
            />
          }
          <div class="actions">
            <generic-button
              variant="primary"
              size="sm"
              [disabled]="busy()"
              (click)="addNode(section)"
            >
              {{ 'challenges.monolith.path.saveNode' | t }}
            </generic-button>
            <generic-button variant="quiet" size="sm" (click)="adding.set(null)">
              {{ 'challenges.monolith.path.cancel' | t }}
            </generic-button>
          </div>
        } @else {
          <div class="actions">
            <generic-button variant="secondary" size="sm" (click)="startNode(section)">
              {{ 'challenges.monolith.path.addNode' | t }}
            </generic-button>
          </div>
        }
      </section>
    } @empty {
      <p class="quiet">{{ 'challenges.monolith.path.noSections' | t }}</p>
    }

    <section class="card">
      <generic-input
        [label]="'challenges.monolith.path.sectionName' | t"
        [maxlength]="120"
        [(value)]="sectionName"
      />
      <div class="actions">
        <generic-button variant="primary" [disabled]="busy()" (click)="addSection()">
          {{ 'challenges.monolith.path.addSection' | t }}
        </generic-button>
      </div>
    </section>
  `,
  styleUrl: './monolith-page.css',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PathEditorPageComponent implements OnInit {
  private readonly api = inject(MonolithChallengesApi);
  private readonly i18n = inject(I18nPort);

  /** The cohort, as `teacher/course/:id` names it. */
  readonly id = input.required<string>();

  readonly kinds = computed(() =>
    KINDS.map(o => ({ value: o.value, label: this.i18n.t(o.label) })),
  );
  readonly sections = signal<PathSection[]>([]);
  readonly challengeOptions = signal<{ value: string; label: string }[]>([]);
  readonly error = signal('');
  readonly busy = signal(false);
  readonly sectionName = signal('');
  readonly adding = signal<string | null>(null);
  readonly kind = signal('CHALLENGE');
  readonly challengeId = signal('');
  readonly title = signal('');
  readonly afterPrevious = signal(true);
  readonly description = signal('');
  readonly resourceUrl = signal('');

  private challenges: Challenge[] = [];

  ngOnInit(): void {
    this.load();
    this.api.challenges(this.id()).subscribe({
      next: found => {
        this.challenges = found;
        this.challengeOptions.set(
          found.map(c => ({
            value: c.id,
            label:
              c.status === 'PUBLISHED'
                ? c.title
                : this.i18n.t('challenges.monolith.path.unpublished', { title: c.title }),
          })),
        );
      },
      error: (e: unknown) => this.error.set(problemText(e, this.i18n)),
    });
  }

  addSection(): void {
    this.run(this.api.createSection(this.id(), this.sectionName(), this.sections().length), () =>
      this.sectionName.set(''),
    );
  }

  startNode(section: PathSection): void {
    this.adding.set(section.id);
    this.challengeId.set('');
    this.title.set('');
    this.description.set('');
    this.resourceUrl.set('');
    this.error.set('');
  }

  afterChallenge(section: PathSection): boolean {
    return section.nodes[section.nodes.length - 1]?.type === 'CHALLENGE';
  }

  addNode(section: PathSection): void {
    const previous: PathNode | undefined = section.nodes[section.nodes.length - 1];
    const challenge = this.challenges.find(c => c.id === this.challengeId());
    const isChallenge = this.kind() === 'CHALLENGE';
    this.run(
      this.api.createNode(section.id, {
        type: this.kind(),
        // A node name takes up to 80 characters and a challenge title up to 200.
        title: this.title().trim() || (isChallenge ? challenge?.title.slice(0, 80) : ''),
        description: isChallenge ? undefined : this.description().trim() || undefined,
        resourceUrl: isChallenge ? undefined : this.resourceUrl().trim() || undefined,
        challengeId: isChallenge ? this.challengeId() || undefined : undefined,
        position: section.nodes.length,
        rule:
          previous && this.afterChallenge(section) && this.afterPrevious()
            ? { op: 'AND', operands: [{ node: previous.id }] }
            : undefined,
      }),
      () => this.adding.set(null),
    );
  }

  private load(): void {
    this.api.path(this.id()).subscribe({
      next: path => this.sections.set(path.sections),
      error: (e: unknown) => this.error.set(problemText(e, this.i18n)),
    });
  }

  private run(call: Observable<unknown>, then: () => void): void {
    this.busy.set(true);
    this.error.set('');
    call.subscribe({
      next: () => {
        this.busy.set(false);
        then();
        this.load();
      },
      error: (e: unknown) => {
        this.busy.set(false);
        this.error.set(problemText(e, this.i18n));
      },
    });
  }
}
