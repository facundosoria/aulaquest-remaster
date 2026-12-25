/** The question bank of a course: `theoretical-challenge/items` answered by `theoretical/questions`. */
import { HttpResponse } from '@angular/common/http';
import { EMPTY, Observable, expand, map, of, reduce } from 'rxjs';

import type { AdapterRoute, Monolith, Page } from '../adapter';
import { numberFor, uuidFor } from './session-ids';
import { toFrontCriterion, toFrontPayload, toMonolithQuestion } from './theory-shapes';

export interface Question {
  id: string;
  cohortId: string;
  type: string;
  versionNumber: number;
  statement: string;
  payload: unknown;
  answerKey: unknown;
  authorId: string;
  updatedAt: string;
}

const ITEMS = '/api/theoretical-challenge/items';
const API = '/api/v1/theoretical';

const summary = (q: Question) => ({
  itemId: numberFor(q.id),
  itemVersionId: numberFor(q.id),
  versionNumber: q.versionNumber,
  statement: q.statement,
  type: q.type,
  authorId: q.authorId,
  totalVersions: q.versionNumber,
  createdAt: q.updatedAt,
  categories: [],
  usedInContents: 0,
});

const item = (q: Question) => ({
  ...summary(q),
  payload: toFrontPayload(q.type, q.payload),
  criterion: toFrontCriterion(q.type, q.payload, q.answerKey),
});

/** Every question of the course: the monolith has no text search nor order, so both are done here. */
export function allQuestions(monolith: Monolith, cohortId: string): Observable<Question[]> {
  const page = (index: number) =>
    monolith.get<Page<Question>>(`${API}/cohorts/${cohortId}/questions`, {
      page: index,
      size: 100,
    });
  return page(0).pipe(
    expand(p => ((p.page + 1) * p.size < p.totalItems ? page(p.page + 1) : EMPTY)),
    reduce((all: Question[], p) => [...all, ...p.items], []),
  );
}

export const THEORY_BANK_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: ITEMS,
    handle: ({ query }, monolith) => {
      const cohortId = query.get('cohortId');
      const size = Number(query.get('size') ?? 20);
      const page = Number(query.get('page') ?? 0);
      const type = query.get('type');
      const text = (query.get('q') ?? '').toLocaleLowerCase('es');
      const questions = cohortId ? allQuestions(monolith, cohortId) : of<Question[]>([]);
      return questions.pipe(
        map(all => {
          const found = all
            .filter(q => !type || q.type === type)
            .filter(q => q.statement.toLocaleLowerCase('es').includes(text))
            .sort((a, b) => b.updatedAt.localeCompare(a.updatedAt));
          return {
            content: found.slice(page * size, (page + 1) * size).map(summary),
            page,
            size,
            totalElements: found.length,
            totalPages: Math.ceil(found.length / size),
          };
        }),
      );
    },
  },
  {
    method: 'POST',
    path: ITEMS,
    handle: ({ query, body }, monolith) =>
      monolith
        .post<Question>(
          `${API}/cohorts/${query.get('cohortId')}/questions`,
          toMonolithQuestion(body),
        )
        .pipe(map(item)),
  },
  {
    method: 'GET',
    path: `${ITEMS}/:id`,
    handle: ({ path }, monolith) =>
      monolith.get<Question>(`${API}/questions/${uuidFor(path['id'])}`).pipe(map(item)),
  },
  {
    method: 'PUT',
    path: `${ITEMS}/:id`,
    handle: ({ path, body }, monolith) =>
      monolith
        .put<Question>(`${API}/questions/${uuidFor(path['id'])}`, toMonolithQuestion(body))
        .pipe(map(item)),
  },
  {
    method: 'DELETE',
    path: `${ITEMS}/:id`,
    handle: ({ path }, monolith) =>
      monolith.send('DELETE', `${API}/questions/${uuidFor(path['id'])}`),
  },
  // A published challenge keeps its own copy of each question: an edit never recalculates grades.
  {
    method: 'POST',
    path: `${ITEMS}/:id/impact`,
    handle: () =>
      of({
        editClassification: 'ERRATUM',
        estimatedSubmissions: 0,
        requeuedAnswers: 0,
        affectedContents: [],
        recalculates: false,
      }),
  },
  // The monolith has no categories: the list is empty and the screens hide the controls.
  {
    method: 'GET',
    path: '/api/theoretical-challenge/item-categories',
    handle: () => of(new HttpResponse({ body: [], status: 200 })),
  },
];
