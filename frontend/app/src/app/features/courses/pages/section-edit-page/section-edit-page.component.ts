import {
  afterNextRender,
  ChangeDetectionStrategy,
  Component,
  computed,
  effect,
  ElementRef,
  inject,
  Injector,
  input,
  signal,
  untracked,
  viewChild,
  ViewEncapsulation,
} from '@angular/core';
import { Router } from '@angular/router';

import { GenericButton, GenericButtonStyle, GenericCallout, GenericCard } from '@2026-p4-fe/ui';

import { I18nPort, TPipe } from '../../../../core/i18n';
import { PageComponent } from '../../../../core/layout/page/page.component';
import { FormSkeletonComponent } from '../../../../core/ui/form-skeleton/form-skeleton.component';
import { FormStepsSkeletonComponent } from '../../../../core/ui/form-skeleton/form-steps-skeleton.component';
import { StickyActionsDirective } from '../../../../core/ui/sticky-actions/sticky-actions.directive';
import { safeReturnUrl } from '../../../../core/utils/safe-return-url';
import { scrollPageToTop } from '../../../../core/utils/scroll-to-top';
import { RoadmapStore } from '../../../roadmap/data-access/roadmap/roadmap.store';
import { CourseRoadmapsService } from '../../../roadmap/data-access/course-roadmaps/course-roadmaps.service';
import { CohortContextFacade } from '../../data-access/cohort-context.facade';
import { CohortGroupsService } from '../../data-access/cohort-groups.service';
import { SECTIONS_PAGE_SIZE, type SectionResponse } from '../../data-access/section.models';
import { SectionsService } from '../../data-access/sections.service';
import { SectionEditorDrawerComponent } from '../cohort-general-page/section-editor-drawer.component';
import { MONOLITH } from '../../../../core/monolith/monolith-mode';
import {
  SectionFormModalComponent,
  type SectionFormValue,
} from '../../ui/section-form-modal/section-form-modal.component';
import { userErrorMessage } from '../../data-access/http-error.utils';

/**
 * «Editar sección» / «Editar subsección» as a page, the same layout as the creation page: its
 * title and the three tabs of the editor drawn as steps beside it, the editor in a card and the
 * buttons fixed at the bottom. The editor is the drawer's one, hosted inline; it saves everything
 * (settings, access, map and unlock rules) and this page goes back to the course.
 */
@Component({
  selector: 'app-section-edit-page',
  imports: [
    SectionFormModalComponent,
    FormSkeletonComponent,
    FormStepsSkeletonComponent,
    StickyActionsDirective,
    GenericButton,
    GenericButtonStyle,
    GenericCallout,
    GenericCard,
    PageComponent,
    SectionEditorDrawerComponent,
    TPipe,
  ],
  templateUrl: './section-edit-page.component.html',
  // Shares the creation page's header strip and sticky footer.
  styleUrl: '../subsection-create-page/subsection-create-page.component.css',
  encapsulation: ViewEncapsulation.None,
  host: {
    class: 'section-form-page',
    'data-hide-course-header': '',
    'data-hide-course-nav': '',
  },
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SectionEditPageComponent {
  private readonly router = inject(Router);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  private readonly i18n = inject(I18nPort);
  private readonly sectionsService = inject(SectionsService);
  private readonly groups = inject(CohortGroupsService);
  private readonly roadmaps = inject(CourseRoadmapsService);
  private readonly facade = inject(CohortContextFacade);
  private readonly store = inject(RoadmapStore);
  /** The monolith has no roadmap behind the sections: nothing to wait for or sync. */
  protected readonly monolith = MONOLITH;
  /** The monolith's section is a title, a description and whether students see it. */
  protected readonly plainForm = viewChild(SectionFormModalComponent);
  readonly saving = signal(false);
  readonly saveError = signal('');

  /** Route `:cohortId` and `:sectionId`. */
  readonly cohortId = input.required<string>();
  readonly sectionId = input.required<string>();
  /** Optional secondary roadmap id when opened from a non-primary roadmap. */
  readonly roadmapId = input<string>();
  /** Optional starting step query param (`general`, `rules`, `content`). */
  readonly stepStart = input<string>();
  /** Query `returnUrl`: the course page the teacher came from. */
  readonly returnUrl = input<string>();

  readonly initialTab = computed<'general' | 'rules' | 'content'>(() => {
    const requested = this.stepStart();
    return requested === 'rules' || requested === 'content' ? requested : 'general';
  });

  protected readonly editor = viewChild(SectionEditorDrawerComponent);

  readonly canWrite = this.facade.canWrite;
  readonly sectionResource = this.sectionsService.getSectionById(() => this.sectionId());
  readonly section = computed(() =>
    this.sectionResource.hasValue() ? this.sectionResource.value() : undefined,
  );
  private readonly sectionList = this.sectionsService.listCohortSections(
    () => this.cohortId(),
    () => 0,
    () => SECTIONS_PAGE_SIZE,
  );
  private readonly groupList = this.groups.listGroups(() => this.cohortId(), { quiet: true });
  private readonly roadmapList = this.roadmaps.listResource(() => this.cohortId(), {
    quiet: true,
  });

  readonly exitUrl = computed(
    () => safeReturnUrl(this.returnUrl() ?? null) ?? `/courses/${this.cohortId()}/general`,
  );
  readonly backLink = computed(() => this.router.parseUrl(this.exitUrl()));

  /** Every subsection inside the section, at any depth, parents before their children. */
  readonly subsections = computed<SectionResponse[]>(() => {
    const all = this.sectionList.hasValue() ? (this.sectionList.value()?.content ?? []) : [];
    const walk = (parentId: string): SectionResponse[] =>
      all
        .filter(item => item.parentSectionId === parentId)
        .sort((a, b) => a.orderIndex - b.orderIndex)
        .flatMap(child => [child, ...walk(child.id)]);
    return walk(this.sectionId());
  });

  /** Groups that see the course's primary roadmap: all of them, or the ones it was assigned to. */
  readonly roadmapGroupIds = computed<readonly string[]>(() => {
    const primary = (this.roadmapList.hasValue() ? (this.roadmapList.value() ?? []) : []).find(
      roadmap => roadmap.isPrimary,
    );
    if (primary?.visibleToAll === false) return primary.groupIds ?? [];
    return (this.groupList.hasValue() ? (this.groupList.value() ?? []) : []).map(g => g.id);
  });

  readonly title = computed(() => {
    this.i18n.lang();
    return this.i18n.t(
      this.section()?.parentSectionId
        ? 'courses.sectionForm.titles.editSubsection'
        : 'courses.sectionForm.titles.editSection',
    );
  });
  readonly loading = computed(
    () =>
      this.sectionResource.isLoading() ||
      (!this.monolith &&
        this.store.roadmapStatus() !== 'ready' &&
        this.store.roadmapStatus() !== 'error'),
  );
  readonly activeIndex = computed(() => {
    const editor = this.editor();
    return editor ? editor.tabs().findIndex(tab => tab.id === editor.activeTab()) : 0;
  });
  readonly isLastStep = computed(() => {
    const editor = this.editor();
    return !editor || this.activeIndex() === editor.tabs().length - 1;
  });

  constructor() {
    // This route has its own store: open the course (or secondary roadmap) so the unit and its rules are there.
    effect(() => {
      const cohortId = this.cohortId();
      const roadmapId = this.roadmapId();
      untracked(() => {
        if (this.monolith) return;
        if (roadmapId) this.store.open(cohortId, roadmapId);
        else this.store.ensureOpen(cohortId);
      });
    });
    // The shell scrolls inside: the page starts at its top, and again once it has loaded.
    effect(() => {
      this.loading();
      untracked(() =>
        afterNextRender(() => scrollPageToTop(this.host.nativeElement), {
          injector: this.injector,
        }),
      );
    });
  }

  savePlain(value: SectionFormValue): void {
    if (this.saving()) return;
    this.saving.set(true);
    this.saveError.set('');
    this.sectionsService
      .updateSection(this.sectionId(), {
        title: value.title,
        description: value.description,
        isVisible: value.isVisible,
      })
      .subscribe({
        next: () => {
          this.sectionsService.invalidateListingCache();
          this.leave();
        },
        error: (error: unknown) => {
          this.saving.set(false);
          this.saveError.set(
            userErrorMessage(error, this.i18n, this.i18n.t('courses.general.createError')),
          );
        },
      });
  }

  goToStep(id: string): void {
    const editor = this.editor();
    if (editor) editor.activeTab.set(id as 'general' | 'rules' | 'content');
  }

  step(offset: number): void {
    const editor = this.editor();
    const target = editor?.tabs()[this.activeIndex() + offset];
    if (target) this.goToStep(target.id);
  }

  /** Saved: course section names are mirrored into the roadmap units, so sync them, then go back. */
  onSaved(): void {
    if (this.monolith) {
      this.leave();
      return;
    }
    this.store.syncSections({
      quiet: true,
      includeSecondary: true,
      onOk: () => this.leave(),
      onError: () => this.leave(),
    });
  }

  leave(): void {
    void this.router.navigateByUrl(this.exitUrl());
  }
}
