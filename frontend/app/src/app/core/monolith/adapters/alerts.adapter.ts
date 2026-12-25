import { map } from 'rxjs';

import type { AdapterRoute, Page } from '../adapter';

const API = '/api/v1/reporting';
const OLD = '/api/backoffice/reports';

/** A threshold or an alert of the monolith: what the old one called course is a cohort. */
type OfCohort = Record<string, unknown> & { cohortId: string | null };

const ofCourse = ({ cohortId, ...rest }: OfCohort) => ({ ...rest, courseId: cohortId });
const forCohort = ({ courseId, ...rest }: Record<string, unknown>) => ({
  ...rest,
  cohortId: courseId,
});

export const ALERT_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: `${OLD}/alert-thresholds`,
    handle: (_, monolith) =>
      monolith.get<OfCohort[]>(`${API}/alert-thresholds`).pipe(map(all => all.map(ofCourse))),
  },
  {
    method: 'POST',
    path: `${OLD}/alert-thresholds`,
    handle: ({ body }, monolith) =>
      monolith.post<OfCohort>(`${API}/alert-thresholds`, forCohort(body)).pipe(map(ofCourse)),
  },
  {
    method: 'PUT',
    path: `${OLD}/alert-thresholds/:id`,
    handle: ({ path, body }, monolith) =>
      monolith
        .put<OfCohort>(`${API}/alert-thresholds/${path['id']}`, forCohort(body))
        .pipe(map(ofCourse)),
  },
  {
    method: 'DELETE',
    path: `${OLD}/alert-thresholds/:id`,
    handle: ({ path }, monolith) =>
      monolith.send('DELETE', `${API}/alert-thresholds/${path['id']}`),
  },
  {
    // The old screen writes the filters in the address.
    method: 'GET',
    path: `${OLD}/alerts/page`,
    handle: ({ original }, monolith) => {
      const query = new URLSearchParams(original.urlWithParams.split('?')[1] ?? '');
      return monolith
        .get<Page<OfCohort>>(`${API}/alerts`, {
          status: query.get('status'),
          cohortId: query.get('courseId'),
          page: Number(query.get('page') ?? 0),
          size: Number(query.get('size') ?? 10),
        })
        .pipe(
          map(found => ({
            content: found.items.map(ofCourse),
            page: found.page,
            size: found.size,
            totalElements: found.totalItems,
          })),
        );
    },
  },
  {
    method: 'GET',
    path: `${OLD}/alerts/summary`,
    handle: (_, monolith) =>
      monolith
        .get<Page<OfCohort>>(`${API}/alerts`, { status: 'ACTIVE', size: 1 })
        .pipe(map(found => ({ activeAlerts: found.totalItems, manualAlerts: 0 }))),
  },
  {
    method: 'POST',
    path: `${OLD}/alerts/evaluate`,
    handle: (_, monolith) => monolith.post(`${API}/alerts/evaluate`),
  },
];
