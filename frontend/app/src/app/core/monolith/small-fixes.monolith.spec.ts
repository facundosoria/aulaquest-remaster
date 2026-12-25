import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { firstValueFrom, of } from 'rxjs';
import { describe, expect, it, vi } from 'vitest';

import { CohortChallengesService } from '../../features/community/data-access/cohort-challenges.service';
import { SectionResourcesContainerComponent } from '../../features/courses/pages/cohort-general-page/section-resources-container.component';
import { helpFromManual } from '../../features/help/data-access/help-source.config';
import { CatalogSummaryService } from '../../features/marketplace/data-access/catalog-summary.service';
import { bellNotices } from '../../features/notifications/data-access/bell-notices';
import { tabForCategory } from '../../features/notifications/data-access/notification-filter-tabs';
import { AuthService } from '../auth/auth.service';
import { I18nPort } from '../i18n';
import { TokenStoreService } from '../services/token-store.service';
import { ENROLLMENT_ROUTES } from './adapters/enrollments.adapter';
import { noticeOf } from './adapters/notifications.adapter';
import { SECTION_ROUTES } from './adapters/sections.adapter';
import { adapterInterceptor } from './monolith.interceptor';
import { sessionRenewalInterceptor } from './session-renewal.interceptor';

const COHORT = '/api/v1/courses/cohorts/c1';

function setup(
  providers: unknown[] = [],
  interceptors = [] as ReturnType<typeof adapterInterceptor>[],
) {
  TestBed.configureTestingModule({
    providers: [
      provideHttpClient(withInterceptors(interceptors)),
      provideHttpClientTesting(),
      ...(providers as []),
    ],
  });
  return TestBed.inject(HttpTestingController);
}

/** The flag is a constant of the build: the tests of one mode set it on the instance. */
const inMonolith = <T extends object>(service: T): T => Object.assign(service, { monolith: true });

describe('old routes the monolith does not have', () => {
  it('does not ask Roadmap for the challenges of a cohort', async () => {
    const backend = setup();
    const service = inMonolith(TestBed.inject(CohortChallengesService));

    const answer = firstValueFrom(service.list('c1'));
    backend.verify();

    expect(await answer).toEqual([]);
  });

  it('does not ask the market for the summary of the cohorts', () => {
    const backend = setup();
    const service = inMonolith(TestBed.inject(CatalogSummaryService));

    TestBed.runInInjectionContext(() => service.summaryResource(() => ['c1']));
    TestBed.tick();

    backend.verify();
  });

  it('reads the help from the guides of the front', () => {
    expect(helpFromManual(true)).toBe(false);
  });
});

describe('a student without a name', () => {
  const i18n = {
    provide: I18nPort,
    useValue: { t: (_key: string, params: { number: string }) => `ID ${params.number}` },
  };
  const row = {
    id: 'e1',
    cohortId: 'c1',
    accountId: 'a1',
    studentNumber: 'G-1',
    status: 'PENDING',
    active: true,
  };

  it('is listed with the text of the dictionary', () => {
    const backend = setup([i18n], [adapterInterceptor(ENROLLMENT_ROUTES)]);
    let answer: { content: { studentName?: string }[] } | undefined;
    TestBed.inject(HttpClient)
      .get<typeof answer>('/api/course/course-cohorts/c1/enrollments')
      .subscribe(value => (answer = value));

    backend
      .expectOne(r => r.url === `${COHORT}/enrollments`)
      .flush({ items: [row], page: 0, size: 100, totalItems: 1 });

    expect(JSON.stringify(answer?.content)).toContain('ID G-1');
  });
});

describe('a file opened with an expired access', () => {
  const DOWNLOAD = '/api/course/course-contents/f1/download-url';

  it('renews the session before giving the address the browser reads', () => {
    const refresh = vi.fn(() => of({}));
    const backend = setup(
      [
        { provide: AuthService, useValue: { refresh } },
        {
          provide: TokenStoreService,
          useValue: {
            isAuthenticated: () => true,
            organizationId: () => 'o1',
            userId: () => 'u1',
          },
        },
      ],
      [adapterInterceptor(SECTION_ROUTES), sessionRenewalInterceptor],
    );
    let url: string | undefined;
    TestBed.inject(HttpClient)
      .get<{ url: string }>(DOWNLOAD)
      .subscribe(value => (url = value.url));

    backend
      .expectOne('/api/v1/auth/me')
      .flush(
        { type: 'urn:aulaquest:problem:unauthenticated' },
        { status: 401, statusText: 'Unauthorized' },
      );
    expect(url).toBeUndefined();
    backend.expectOne('/api/v1/auth/me').flush({});

    expect(refresh).toHaveBeenCalledOnce();
    expect(url).toBe('/api/v1/courses/contents/f1/file');
  });

  it('asks for the address when the link of the section list is clicked', () => {
    const popup = { opener: {}, close: vi.fn(), location: { replace: vi.fn() } };
    const open = vi.spyOn(window, 'open').mockReturnValue(popup as unknown as Window);
    const getDownloadUrl = vi.fn(() => of({ url: '/file' }));
    const click = new MouseEvent('click', { cancelable: true });

    SectionResourcesContainerComponent.prototype.openMonolithFile.call(
      { contentService: { getDownloadUrl } } as never,
      click,
      { id: 'f1' } as never,
    );

    expect(click.defaultPrevented).toBe(true);
    expect(popup.location.replace).toHaveBeenCalledWith('/file');
    open.mockRestore();
  });
});

describe('the notice of new terms', () => {
  const notice = noticeOf({
    id: 'n1',
    kind: 'TERMS_PUBLISHED',
    category: 'ACCOUNT',
    title: 'Hay términos nuevos',
    body: 'Revisalos y aceptalos',
    link: '/terms',
    createdAt: '2026-01-01T00:00:00Z',
    readAt: null,
  });

  it('leads to the screen that accepts them, under the System filter', () => {
    expect(notice.targetUrl).toBe('/accept-terms');
    expect(notice.category).toBe('ACCOUNT');
    expect(tabForCategory(notice.category)).toBe('SYSTEM');
  });

  it('stays in the bell, with or without the chat', () => {
    expect(bellNotices([notice], false)).toEqual([notice]);
    expect(bellNotices([notice], true)).toEqual([notice]);
  });
});
