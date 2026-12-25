import { HttpResponse } from '@angular/common/http';
import { map, of, switchMap, tap } from 'rxjs';

import { onSessionReset } from '../../auth/session-reset';
import type { AdapterRoute, Monolith } from '../adapter';

/** Sections of a cohort and their links and files (steps 7, 8, 9, 21 and 22). */

const API = '/api/v1/courses';

interface Content {
  id: string;
  kind: 'LINK' | 'FILE';
  title: string;
  description: string | null;
  url: string | null;
  fileName: string | null;
  mediaType: string | null;
  size: number | null;
  version: number;
}

interface Section {
  id: string;
  title: string;
  description: string | null;
  visible: boolean;
  version: number;
  contents: Content[];
}

/**
 * The old routes name a section or a content alone; the monolith answers them only as part of a
 * cohort and changes them with their whole state. What was last read supplies the rest.
 */
const cohortOfSection = new Map<string, string>();
const sectionOfContent = new Map<string, { sectionId: string; content: Content }>();
onSessionReset(() => {
  cohortOfSection.clear();
  sectionOfContent.clear();
});

function remember(section: Section, cohortId?: string): Section {
  if (cohortId) cohortOfSection.set(section.id, cohortId);
  for (const content of section.contents) {
    sectionOfContent.set(content.id, { sectionId: section.id, content });
  }
  return section;
}

const sectionsOf = (monolith: Monolith, cohortId: string) =>
  monolith
    .get<Section[]>(`${API}/cohorts/${cohortId}/sections`)
    .pipe(map(sections => sections.map(section => remember(section, cohortId))));

const readSection = (monolith: Monolith, id: string) =>
  monolith.get<Section>(`${API}/sections/${id}`).pipe(map(section => remember(section)));

const oldSection = (section: Section, orderIndex: number) => ({
  id: section.id,
  courseCohortId: cohortOfSection.get(section.id) ?? '',
  title: section.title,
  description: section.description ?? '',
  parentSectionId: null,
  orderIndex,
  isVisible: section.visible,
  isActive: true,
  activeActivityCount: 0,
});

const oldContent = (content: Content, sectionId: string, cohortId: string) => ({
  id: content.id,
  courseCohortId: cohortId,
  courseSectionId: sectionId,
  type: content.kind,
  title: content.title,
  description: content.description,
  externalUrl: content.url,
  fileName: content.fileName,
  contentType: content.mediaType,
  size: content.size,
  status: 'READY',
  createdDatetime: null,
  rowVersion: content.version,
});

const contentsOf = (section: Section) =>
  section.contents.map(content =>
    oldContent(content, section.id, cohortOfSection.get(section.id) ?? ''),
  );

const sectionPage = (sections: Section[], page: number, size: number) => ({
  content: sections
    .slice(page * size, (page + 1) * size)
    .map((section, index) => oldSection(section, page * size + index)),
  page,
  size,
  totalElements: sections.length,
  totalPages: Math.ceil(sections.length / size),
});

/** The new content, out of the section the monolith answers with or on its own. */
const published = (monolith: Monolith, sectionId: string, id: string) =>
  readSection(monolith, sectionId).pipe(
    map(section => contentsOf(section).find(content => content.id === id)),
  );

export const SECTION_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: '/api/course/course-cohorts/:id/sections',
    handle: ({ path, query }, monolith) =>
      sectionsOf(monolith, path['id']).pipe(
        map(sections =>
          sectionPage(sections, Number(query.get('page') ?? 0), Number(query.get('size') ?? 100)),
        ),
      ),
  },
  {
    method: 'POST',
    path: '/api/course/course-cohorts/:id/sections',
    handle: ({ path, body }, monolith) =>
      monolith
        .post<Section>(`${API}/cohorts/${path['id']}/sections`, {
          title: body['title'],
          description: body['description'] ?? '',
        })
        .pipe(
          // The monolith creates every section hidden.
          switchMap(section =>
            body['isVisible'] === true
              ? monolith.put<Section>(`${API}/sections/${section.id}`, {
                  title: section.title,
                  description: section.description,
                  visible: true,
                  version: section.version,
                })
              : of(section),
          ),
          map(
            section =>
              new HttpResponse({
                status: 201,
                body: oldSection(remember(section, path['id']), 0),
              }),
          ),
        ),
  },
  {
    method: 'PUT',
    path: '/api/course/course-cohorts/:id/sections/order',
    handle: ({ path, body }, monolith) =>
      monolith
        .put<Section[]>(`${API}/cohorts/${path['id']}/sections/order`, {
          ids: body['orderedSectionIds'],
        })
        .pipe(
          map(sections =>
            sectionPage(
              sections.map(section => remember(section, path['id'])),
              0,
              Math.max(sections.length, 1),
            ),
          ),
        ),
  },
  {
    method: 'GET',
    path: '/api/course/course-sections/:id',
    handle: ({ path }, monolith) =>
      readSection(monolith, path['id']).pipe(map(section => oldSection(section, 0))),
  },
  {
    method: 'PUT',
    path: '/api/course/course-sections/:id',
    handle: ({ path, body }, monolith) =>
      readSection(monolith, path['id']).pipe(
        switchMap(current =>
          monolith.put<Section>(`${API}/sections/${current.id}`, {
            title: body['title'] ?? current.title,
            description: body['description'] ?? current.description,
            visible: body['isVisible'] ?? current.visible,
            version: current.version,
          }),
        ),
        map(section => oldSection(remember(section), 0)),
      ),
  },
  {
    method: 'DELETE',
    path: '/api/course/course-sections/:id',
    handle: ({ path }, monolith) => monolith.send('DELETE', `${API}/sections/${path['id']}`),
  },
  {
    // The monolith has no access restrictions: every section has none.
    method: 'GET',
    path: '/api/course/course-sections/:id/restrictions',
    handle: () => of({ operator: 'ALL', onUnmet: 'LOCKED', conditions: [] }),
  },
  {
    // Nor groups.
    method: 'GET',
    path: '/api/course/course-cohorts/:id/groups',
    handle: () => of([]),
  },
  {
    // Nor course imports: none is ever left open.
    method: 'GET',
    path: '/api/course/course-imports',
    handle: () => of([]),
  },
  {
    method: 'GET',
    path: '/api/course/course-cohorts/:id/contents',
    handle: ({ path, original }, monolith) => {
      const asked = new URL(original.urlWithParams, 'http://old').searchParams;
      const sectionId = asked.get('course_section_id');
      return sectionsOf(monolith, path['id']).pipe(
        map(sections =>
          sections.filter(section => !sectionId || section.id === sectionId).flatMap(contentsOf),
        ),
        // Every content lives in a section, so the cohort itself has none.
        map(contents =>
          sectionId || asked.has('all_sections') || asked.has('include_sections') ? contents : [],
        ),
      );
    },
  },
  {
    method: 'GET',
    path: '/api/course/course-sections/:id/contents',
    handle: ({ path }, monolith) => readSection(monolith, path['id']).pipe(map(contentsOf)),
  },
  {
    // A link or a video. A file goes straight to `.../files` with its bytes.
    method: 'POST',
    path: '/api/course/course-cohorts/:id/contents',
    handle: ({ body }, monolith) => {
      const sectionId = body['courseSectionId'] as string;
      return monolith
        .post<Content>(`${API}/sections/${sectionId}/links`, {
          title: body['title'],
          description: '',
          url: body['externalUrl'],
        })
        .pipe(
          switchMap(content => published(monolith, sectionId, content.id)),
          map(content => new HttpResponse({ status: 201, body: { content } })),
        );
    },
  },
  {
    method: 'POST',
    path: '/api/course/course-sections/:id/files',
    handle: ({ path, original }, monolith) => {
      const file = original.body as File;
      const title = new URL(original.urlWithParams, 'http://old').searchParams.get('title');
      return monolith
        .send<Content>('POST', `${API}/sections/${path['id']}/files`, {
          // The monolith takes the bytes as they are, whatever the file says it is.
          body: new Blob([file], { type: 'application/octet-stream' }),
          query: { name: file.name, title },
        })
        .pipe(switchMap(response => published(monolith, path['id'], response.body!.id)));
    },
  },
  {
    method: 'PATCH',
    path: '/api/course/course-contents/:id',
    handle: ({ path, body }, monolith) => {
      const known = sectionOfContent.get(path['id']);
      // Only what a screen listed can be edited, so the id is known by then.
      return monolith
        .put<Content>(`${API}/contents/${path['id']}`, {
          title: body['title'] ?? known?.content.title,
          description: body['description'] ?? known?.content.description ?? '',
          url: body['externalUrl'] ?? known?.content.url,
          version: known?.content.version,
        })
        .pipe(
          tap(content => known && sectionOfContent.set(content.id, { ...known, content })),
          map(content =>
            oldContent(
              content,
              known?.sectionId ?? '',
              cohortOfSection.get(known?.sectionId ?? '') ?? '',
            ),
          ),
        );
    },
  },
  {
    method: 'DELETE',
    path: '/api/course/course-contents/:id',
    handle: ({ path }, monolith) => monolith.send('DELETE', `${API}/contents/${path['id']}`),
  },
  {
    // Same origin and session cookie: the file route is itself the address to read it. The browser
    // reads it outside the interceptors, so asking who I am first renews an access that expired.
    method: 'GET',
    path: '/api/course/course-contents/:id/download-url',
    handle: ({ path }, monolith) =>
      monolith.get('/api/v1/auth/me').pipe(
        map(() => ({
          url: `${API}/contents/${path['id']}/file`,
          expiresAt: new Date(Date.now() + 3_600_000).toISOString(),
        })),
      ),
  },
];
