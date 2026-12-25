/** The routes of the monolith that the small screens of this folder call. `/api/v1` is not case converted. */
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { EMPTY, Observable, expand, reduce, switchMap } from 'rxjs';

import { skipErrorToast } from '../../../core/http';
import { ApiError } from '../../../core/models/problem-details.model';

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
}

export interface Challenge {
  id: string;
  cohortId: string;
  status: 'DRAFT' | 'PUBLISHED' | 'ARCHIVED';
  title: string;
  difficulty: string;
  mandatory: boolean;
  retries?: number;
  approvalThreshold: number;
  timeLimitMinutes: number | null;
  coins: number | null;
  xp: number | null;
}

export interface Question {
  id: string;
  type: string;
  statement: string;
}

export interface Composition {
  frozen: boolean;
  entries: { questionId: string; points: number }[];
}

export interface PathNode {
  id: string;
  type: 'CONTENT' | 'CHALLENGE';
  title: string;
  challengeId: string | null;
  position: number;
  description?: string | null;
  resourceUrl?: string | null;
  state?: 'LOCKED' | 'AVAILABLE' | 'PASSED' | 'DONE';
}

export interface PathSection {
  id: string;
  name: string;
  position: number;
  state?: string;
  nodes: PathNode[];
}

export interface TeacherPath {
  sections: PathSection[];
}

export interface StudentPath extends TeacherPath {
  xp: { total: number };
  level: { level: number; xpToNextLevel: number | null };
}

/** Why the monolith cannot publish a challenge yet, by the `reason` of `content-not-ready`. */
const NOT_READY: Readonly<Record<string, string>> = {
  NO_COMPOSITION:
    'El desafío todavía no tiene preguntas guardadas: elegilas, que sumen 100 puntos y guardalas antes de publicar.',
  NO_CONTENT_MODULE: 'Este tipo de desafío todavía no se puede publicar.',
};

/** What the monolith said went wrong, with the fields it named. */
export function problemText(error: unknown): string {
  const body = (
    error instanceof ApiError
      ? error.problem
      : error instanceof HttpErrorResponse
        ? error.error
        : null
  ) as {
    detail?: string;
    reason?: string;
    errors?: { field?: string; message?: string }[];
  } | null;
  const notReady = body?.reason ? NOT_READY[body.reason] : undefined;
  if (notReady) return notReady;
  const fields = (body?.errors ?? []).map(e => `${e.field}: ${e.message}`).join('; ');
  return (
    [body?.detail, fields].filter(Boolean).join(' ') ||
    'No se pudo completar la operación. Revisá la conexión y probá otra vez.'
  );
}

const CHALLENGES = '/api/v1/challenges';
const ROADMAP = '/api/v1/roadmap';
const THEORETICAL = '/api/v1/theoretical';

@Injectable({ providedIn: 'root' })
export class MonolithChallengesApi {
  private readonly http = inject(HttpClient);

  private get<T>(url: string, params?: Record<string, string | number>): Observable<T> {
    return this.http.get<T>(url, { params, context: skipErrorToast() });
  }

  private post<T>(url: string, body: unknown = null): Observable<T> {
    return this.http.post<T>(url, body, { context: skipErrorToast() });
  }

  private every<T>(url: string): Observable<T[]> {
    const page = (index: number) => this.get<Page<T>>(url, { page: index, size: 100 });
    return page(0).pipe(
      expand(p => ((p.page + 1) * p.size < p.totalItems ? page(p.page + 1) : EMPTY)),
      reduce((all: T[], p) => [...all, ...p.items], []),
    );
  }

  challenges(cohortId: string): Observable<Challenge[]> {
    return this.every(`${CHALLENGES}/cohorts/${cohortId}/challenges`);
  }

  createChallenge(cohortId: string, body: Record<string, unknown>): Observable<Challenge> {
    return this.post(`${CHALLENGES}/cohorts/${cohortId}/challenges`, body);
  }

  publish(challengeId: string): Observable<Challenge> {
    return this.post(`${CHALLENGES}/challenges/${challengeId}/publish`);
  }

  attempt(attemptId: string): Observable<{ annulledAt?: string }> {
    return this.get(`${CHALLENGES}/attempts/${attemptId}`);
  }

  revisions(attemptId: string): Observable<{ kind: string; reason: string }[]> {
    return this.get(`${CHALLENGES}/attempts/${attemptId}/revisions`);
  }

  /** Annuls a delivered attempt. The revision the teacher saw is the number of changes so far. */
  annul(attemptId: string, reason: string): Observable<unknown> {
    const attempt = `${CHALLENGES}/attempts/${attemptId}`;
    return this.get<unknown[]>(`${attempt}/revisions`).pipe(
      switchMap(revisions =>
        this.post(`${attempt}/annulment`, {
          id: crypto.randomUUID(),
          expectedRevision: revisions.length,
          reason,
        }),
      ),
    );
  }

  questions(cohortId: string): Observable<Question[]> {
    return this.every(`${THEORETICAL}/cohorts/${cohortId}/questions`);
  }

  composition(challengeId: string): Observable<Composition> {
    return this.get(`${THEORETICAL}/challenges/${challengeId}/composition`);
  }

  compose(challengeId: string, entries: Composition['entries']): Observable<Composition> {
    return this.http.put<Composition>(
      `${THEORETICAL}/challenges/${challengeId}/composition`,
      { shuffleQuestions: false, entries, pools: [] },
      { context: skipErrorToast() },
    );
  }

  path(cohortId: string): Observable<TeacherPath> {
    return this.get(`${ROADMAP}/cohorts/${cohortId}/roadmap`);
  }

  myPath(cohortId: string): Observable<StudentPath> {
    return this.get(`${ROADMAP}/cohorts/${cohortId}/roadmap/me`);
  }

  createSection(cohortId: string, name: string, position: number): Observable<PathSection> {
    return this.post(`${ROADMAP}/cohorts/${cohortId}/roadmap/sections`, { name, position });
  }

  createNode(sectionId: string, body: Record<string, unknown>): Observable<PathNode> {
    return this.post(`${ROADMAP}/sections/${sectionId}/nodes`, body);
  }
}
