import { of } from 'rxjs';

import type { AdapterRoute } from '../adapter';

/**
 * What the course page reads from the old roadmap service. The monolith path has no link to the
 * course sections, so the page gets one empty primary roadmap: the nodes are walked from "Camino".
 */

export const ROADMAP_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: '/api/roadmap/courses/:courseId/roadmaps',
    handle: ({ path }) =>
      of({
        data: [
          {
            roadmapId: path['courseId'],
            courseId: path['courseId'],
            name: 'Camino del curso',
            isPrimary: true,
            progressScope: 'COURSE',
            archived: false,
            createdAt: '',
          },
        ],
      }),
  },
  {
    method: 'GET',
    path: '/api/roadmap/courses/:courseId',
    handle: ({ path }) =>
      of({
        data: {
          id: path['courseId'],
          courseId: path['courseId'],
          archived: false,
          sections: [],
        },
      }),
  },
  // The monolith has no badges nor recovery jobs: there are none to list.
  {
    method: 'GET',
    path: '/api/roadmap/courses/:courseId/recovery-jobs',
    handle: () => of({ data: [] }),
  },
  {
    method: 'GET',
    path: '/api/roadmap/courses/:courseId/badges',
    handle: () => of({ data: [] }),
  },
  {
    method: 'GET',
    path: '/api/roadmap/courses/:courseId/students/:studentId/badges',
    handle: () => of({ data: { earned: [], pending: [] } }),
  },
];
