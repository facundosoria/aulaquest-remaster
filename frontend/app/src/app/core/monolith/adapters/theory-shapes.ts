/**
 * Shapes of a theoretical question: the old service (lists of texts and indexes) and the monolith
 * (`{id, text}` items and keys by id, `theoretical/domain/rules/QuestionShapes.java`).
 */

export interface Item {
  id: string;
  text: string;
}

type Json = Record<string, unknown>;

const list = <T = unknown>(value: unknown): T[] => (Array.isArray(value) ? (value as T[]) : []);

const record = (value: unknown): Json =>
  value !== null && typeof value === 'object' && !Array.isArray(value) ? (value as Json) : {};

const items = (prefix: string, texts: unknown): Item[] =>
  list<string>(texts).map((text, index) => ({ id: `${prefix}${index + 1}`, text }));

/** The texts the screens use as identity: a repeated one gets a number so both stay selectable. */
export function textsOf(value: unknown): string[] {
  const seen = new Map<string, number>();
  return list<Item>(value).map(item => {
    const times = (seen.get(item.text) ?? 0) + 1;
    seen.set(item.text, times);
    return times === 1 ? item.text : `${item.text} (${times})`;
  });
}

const textById = (value: unknown): Map<string, string> => {
  const texts = textsOf(value);
  return new Map(list<Item>(value).map((item, index) => [item.id, texts[index]]));
};

const idByText = (value: unknown): Map<string, string> => {
  const texts = textsOf(value);
  return new Map(list<Item>(value).map((item, index) => [texts[index], item.id]));
};

const floorOf = (criterion: Json): Json => {
  const floor = record(criterion['scoring'])['floor'];
  return floor === -100 ? { floor } : {};
};

/** Shares of 100 among the right options, the last one taking the rounding (5 decimals). */
function equalShares(ids: readonly string[]): Json {
  const share = Math.floor(10_000_000 / ids.length) / 100_000;
  return Object.fromEntries(
    ids.map((id, index) => [
      id,
      index === ids.length - 1 ? Number((100 - share * (ids.length - 1)).toFixed(5)) : share,
    ]),
  );
}

/** `{payload, criterion}` of the editor to `{payload, answerKey}` of the monolith. */
export function toMonolithQuestion(body: Json): Json {
  const type = body['type'] as string;
  const payload = record(body['payload']);
  const criterion = record(body['criterion']);
  const question = (newPayload: Json, answerKey: Json): Json => ({
    type,
    statement: body['statement'],
    payload: newPayload,
    answerKey,
  });
  switch (type) {
    case 'MULTIPLE_CHOICE': {
      const options = items('o', payload['options']);
      const multiple = payload['multipleAnswers'] === true;
      if (!multiple) {
        const correct = options[Number(criterion['correctIndex'] ?? 0)]?.id ?? '';
        return question({ options, multiple }, { mode: 'SINGLE', correct, ...floorOf(criterion) });
      }
      const weights = list<number>(criterion['weights']);
      const right = list<number>(criterion['correctIndexes']).map(index => options[index]?.id);
      return question(
        { options, multiple },
        {
          mode: 'WEIGHTED',
          weights: weights.length
            ? Object.fromEntries(options.map((option, index) => [option.id, weights[index] ?? 0]))
            : equalShares(right.filter(id => id !== undefined)),
          ...floorOf(criterion),
        },
      );
    }
    case 'TRUE_FALSE':
      return question({}, { value: criterion['correctValue'], ...floorOf(criterion) });
    case 'SHORT_ANSWER':
      return question({}, { accepted: list(criterion['answers']), typoTolerance: false });
    case 'NUMERIC':
      return question(
        {},
        {
          value: criterion['expected_value'] ?? criterion['expectedValue'],
          tolerance: criterion['tolerance'] ?? 0,
        },
      );
    case 'MATCHING': {
      const left = items('l', payload['left']);
      const right = items('r', payload['right']);
      const leftIds = idByText(left);
      const rightIds = idByText(right);
      return question(
        { left, right },
        {
          pairs: Object.fromEntries(
            list<{ left: string; right: string }>(criterion['pairs']).map(pair => [
              leftIds.get(pair.left),
              rightIds.get(pair.right),
            ]),
          ),
        },
      );
    }
    case 'ORDERING': {
      const elements = items('i', payload['items']);
      const ids = idByText(elements);
      return question(
        { items: elements },
        { order: list<string>(criterion['order']).map(text => ids.get(text)) },
      );
    }
    case 'OPEN_ANSWER': {
      const rubric = criterion['rubric'];
      return question(payload, rubric ? { rubric } : {});
    }
    default:
      return question(payload, criterion);
  }
}

/** The payload the old screens read. */
export function toFrontPayload(type: string, payload: unknown): Json {
  const value = record(payload);
  switch (type) {
    case 'MULTIPLE_CHOICE':
      return { options: textsOf(value['options']), multipleAnswers: value['multiple'] === true };
    case 'MATCHING':
      return { left: textsOf(value['left']), right: textsOf(value['right']) };
    case 'ORDERING':
      return { items: textsOf(value['items']) };
    default:
      return value;
  }
}

/** The key of the monolith as the `criterion` of the editor. */
export function toFrontCriterion(type: string, payload: unknown, answerKey: unknown): Json {
  const value = record(payload);
  const key = record(answerKey);
  const scoring = key['floor'] === undefined ? {} : { scoring: { floor: key['floor'] } };
  switch (type) {
    case 'MULTIPLE_CHOICE': {
      const options = list<Item>(value['options']);
      if (key['mode'] === 'SINGLE') {
        return { correctIndex: options.findIndex(o => o.id === key['correct']), ...scoring };
      }
      const weights = record(key['weights']);
      return {
        correctIndex: 0,
        weights: options.map(option => Number(weights[option.id] ?? 0)),
        scoring: { mode: 'WEIGHTED', ...('scoring' in scoring ? scoring.scoring : {}) },
      };
    }
    case 'TRUE_FALSE':
      return { correctValue: key['value'], ...scoring };
    case 'SHORT_ANSWER':
      return { answers: list(key['accepted']) };
    case 'NUMERIC':
      return { expectedValue: key['value'], tolerance: key['tolerance'] };
    case 'MATCHING': {
      const left = textById(value['left']);
      const right = textById(value['right']);
      return {
        pairs: Object.entries(record(key['pairs'])).map(([l, r]) => ({
          left: left.get(l),
          right: right.get(r as string),
        })),
      };
    }
    case 'ORDERING': {
      const texts = textById(value['items']);
      return { order: list<string>(key['order']).map(id => texts.get(id)) };
    }
    default:
      return key;
  }
}

/** A response of the attempt page as the monolith reads it; `payload` is the monolith's. */
export function toMonolithAnswer(type: string, payload: unknown, response: unknown): Json {
  const value = record(payload);
  const given = record(response);
  switch (type) {
    case 'MULTIPLE_CHOICE': {
      const options = list<Item>(value['options']);
      const indexes = Array.isArray(given['selectedIndexes'])
        ? list<number>(given['selectedIndexes'])
        : given['selectedIndex'] === undefined
          ? []
          : [Number(given['selectedIndex'])];
      return { selected: indexes.map(index => options[index]?.id) };
    }
    case 'SHORT_ANSWER':
    case 'OPEN_ANSWER':
      return { text: given['answer'] };
    case 'MATCHING': {
      const left = idByText(value['left']);
      const right = idByText(value['right']);
      return {
        pairs: Object.fromEntries(
          list<{ left: string; right: string }>(given['pairs']).map(pair => [
            left.get(pair.left),
            right.get(pair.right),
          ]),
        ),
      };
    }
    case 'ORDERING': {
      const ids = idByText(value['items']);
      return { order: list<string>(given['order']).map(text => ids.get(text)) };
    }
    default:
      return given;
  }
}

/** A saved answer of the monolith as the response the attempt page writes. */
export function toFrontResponse(type: string, payload: unknown, answer: unknown): unknown {
  if (answer === null || answer === undefined) return undefined;
  const value = record(payload);
  const saved = record(answer);
  switch (type) {
    case 'MULTIPLE_CHOICE': {
      const options = list<Item>(value['options']);
      const indexes = list<string>(saved['selected']).map(id =>
        options.findIndex(o => o.id === id),
      );
      return value['multiple'] === true
        ? { selectedIndexes: indexes }
        : { selectedIndex: indexes[0] };
    }
    case 'SHORT_ANSWER':
    case 'OPEN_ANSWER':
      return { answer: saved['text'] };
    case 'MATCHING': {
      const left = textById(value['left']);
      const right = textById(value['right']);
      return {
        pairs: Object.entries(record(saved['pairs'])).map(([l, r]) => ({
          left: left.get(l),
          right: right.get(r as string),
        })),
      };
    }
    case 'ORDERING': {
      const texts = textById(value['items']);
      return { order: list<string>(saved['order']).map(id => texts.get(id)) };
    }
    default:
      return saved;
  }
}

/** The types the monolith has (`theoretical/domain/rules/QuestionType.java`). */
export const MONOLITH_QUESTION_TYPES: readonly string[] = [
  'MULTIPLE_CHOICE',
  'TRUE_FALSE',
  'SHORT_ANSWER',
  'NUMERIC',
  'MATCHING',
  'ORDERING',
  'OPEN_ANSWER',
];
