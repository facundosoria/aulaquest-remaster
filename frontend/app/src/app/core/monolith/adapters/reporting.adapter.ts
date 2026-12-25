import { HttpErrorResponse } from '@angular/common/http';
import { Observable, map, shareReplay, switchMap, throwError } from 'rxjs';

import { onSessionReset } from '../../auth/session-reset';
import type { AdapterRoute, Monolith } from '../adapter';

/** `CohortPanelResponse` of the monolith. */
export interface Panel {
  cohortId: string;
  students: PanelStudent[];
  riskDistribution: Record<string, number>;
  approvalRate: number | null;
}

export interface PanelStudent {
  accountId: string;
  firstNames: string;
  lastNames: string;
  studentNumber: string | null;
  lastActivityAt: string | null;
  attempts: number;
  challengesPassed: number;
  challengesFailed: number;
  livesExhausted: number;
  riskLevel: string;
  riskFactors: string[];
}

export const panelUrl = (cohort: string): string => `/api/v1/reporting/cohorts/${cohort}/panel`;

/** The names are asked one student at a time; the panel of the cohort answers all of them. */
const NAMES_FRESH_MS = 30_000;
const names = new Map<string, { at: number; panel: Observable<Panel> }>();
onSessionReset(() => names.clear());

function panelOf(monolith: Monolith, cohort: string): Observable<Panel> {
  const known = names.get(cohort);
  if (known && Date.now() - known.at < NAMES_FRESH_MS) return known.panel;
  const panel = monolith.get<Panel>(panelUrl(cohort)).pipe(shareReplay(1));
  names.set(cohort, { at: Date.now(), panel });
  return panel;
}

export const REPORTING_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: '/api/backoffice/reports/courses/:id/teacher',
    handle: ({ path }, monolith) =>
      monolith.get<Panel>(panelUrl(path['id'])).pipe(
        map(panel => ({
          courseId: panel.cohortId,
          students: panel.students.map(s => ({
            courseId: panel.cohortId,
            studentId: s.accountId,
            lastActivityAt: s.lastActivityAt,
            attempts: s.attempts,
            passed: s.challengesPassed,
            failed: s.challengesFailed,
            challengesPassed: s.challengesPassed,
            challengesFailed: s.challengesFailed,
            livesExhausted: s.livesExhausted,
            riskLevel: s.riskLevel,
            riskFactors: s.riskFactors.join(','),
            riskComputedAt: null,
            previousRiskLevel: null,
          })),
          riskDistribution: panel.riskDistribution,
          courseApprovalRate: panel.approvalRate === null ? null : Number(panel.approvalRate),
          // The monolith reads its own tables: there is no ingestion to be late.
          freshness: null,
        })),
      ),
  },
  {
    method: 'GET',
    path: '/api/users/profile/:id/cohorts/:cohortId',
    handle: ({ path }, monolith) =>
      panelOf(monolith, path['cohortId']).pipe(
        switchMap(panel => {
          const student = panel.students.find(s => s.accountId === path['id']);
          if (!student) return throwError(() => new HttpErrorResponse({ status: 404 }));
          return [
            {
              id: student.accountId,
              firstNames: student.firstNames,
              lastNames: student.lastNames,
              email: null,
              legajo: student.studentNumber,
            },
          ];
        }),
      ),
  },
];
