import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { adapterInterceptor } from '../monolith.interceptor';
import { numberFor, uuidFor } from './session-ids';
import { THEORY_BANK_ROUTES } from './theory-bank.adapter';
import {
  toFrontCriterion,
  toFrontResponse,
  toMonolithAnswer,
  toMonolithQuestion,
} from './theory-shapes';

describe('theoretical bank adapter', () => {
  let http: HttpClient;
  let backend: HttpTestingController;

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(withInterceptors([adapterInterceptor(THEORY_BANK_ROUTES)])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpClient);
    backend = TestBed.inject(HttpTestingController);
  });

  afterEach(() => backend.verify());

  it('gives each id a stable number and takes it back', () => {
    expect([numberFor('a'), numberFor('b'), numberFor('a')]).toEqual([1, 2, 1]);
    expect(uuidFor('2')).toBe('b');
  });

  it('writes choices with ids and reads them back as indexes', () => {
    const question = toMonolithQuestion({
      type: 'MULTIPLE_CHOICE',
      statement: 'S',
      payload: { options: ['x', 'y'] },
      criterion: { correctIndex: 1 },
    });
    expect(question['answerKey']).toEqual({ mode: 'SINGLE', correct: 'o2' });
    expect(toFrontCriterion('MULTIPLE_CHOICE', question['payload'], question['answerKey'])).toEqual(
      { correctIndex: 1 },
    );
    const answer = toMonolithAnswer('MULTIPLE_CHOICE', question['payload'], { selectedIndex: 0 });
    expect(answer).toEqual({ selected: ['o1'] });
    expect(toFrontResponse('MULTIPLE_CHOICE', question['payload'], answer)).toEqual({
      selectedIndex: 0,
    });
  });

  it('writes matching keys and answers by id', () => {
    const question = toMonolithQuestion({
      type: 'MATCHING',
      statement: 'S',
      payload: { left: ['a', 'b'], right: ['2', '1'] },
      criterion: {
        pairs: [
          { left: 'a', right: '1' },
          { left: 'b', right: '2' },
        ],
      },
    });
    expect(question['answerKey']).toEqual({ pairs: { l1: 'r2', l2: 'r1' } });
    expect(
      toMonolithAnswer('MATCHING', question['payload'], { pairs: [{ left: 'b', right: '1' }] }),
    ).toEqual({ pairs: { l2: 'r2' } });
  });

  it('answers the bank item by number with the question of the monolith', () => {
    let item: { itemId: number; criterion: unknown } | undefined;
    http
      .get<typeof item>(`/api/theoretical-challenge/items/${numberFor('q-1')}`)
      .subscribe(value => (item = value));
    backend.expectOne('/api/v1/theoretical/questions/q-1').flush({
      id: 'q-1',
      type: 'TRUE_FALSE',
      versionNumber: 1,
      statement: 'S',
      payload: {},
      answerKey: { value: false },
    });
    expect(item?.itemId).toBe(1);
    expect(item?.criterion).toEqual({ correctValue: false });
  });
});
