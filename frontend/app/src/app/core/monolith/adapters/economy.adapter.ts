import { EMPTY, Observable, concatMap, expand, map, of, reduce } from 'rxjs';

import type { AdapterRoute, Monolith, Page } from '../adapter';

/** `AccountResponse` of the monolith. */
export interface Account {
  balance: number;
  lives: number;
  reservedLives: number;
  maxLives: number;
  status: string;
}

export interface CoinMovement {
  id: string;
  type: string;
  amount: number;
  balanceAfter: number;
  description: string | null;
  reversalOf: string | null;
  createdAt: string;
}

export interface LifeMovement {
  id: string;
  type: string;
  quantity: number;
  livesAfter: number;
  createdAt: string;
}

export interface Item {
  id: string;
  itemType: string;
  effect: string | null;
  name: string;
  uses: number | null;
  remainingUses: number | null;
  durationMinutes: number | null;
  challengeScope: string | null;
  usableInExams: boolean;
  status: string;
  acquiredAt: string;
}

/** Old name of each movement type; a type not listed keeps its name. */
const COIN_TYPES: Readonly<Record<string, string>> = {
  PURCHASE_DEBIT: 'DIRECT_PURCHASE_DEBIT',
  REVERSAL: 'COINS_REVERSAL',
  CHALLENGE_ADJUST_CREDIT: 'CHALLENGE_ADJUSTMENT_CREDIT',
  CHALLENGE_ADJUST_DEBIT: 'CHALLENGE_ADJUSTMENT_DEBIT',
};
const LIFE_TYPES: Readonly<Record<string, string>> = {
  PURCHASE_CREDIT: 'LIFE_PURCHASE_CREDIT',
  CHALLENGE_DEBIT: 'CHALLENGE_DEDUCT',
  RECOVERY_CREDIT: 'CHALLENGE_RECOVERY_CREDIT',
  CHALLENGE_ADJUST_CREDIT: 'CHALLENGE_LOSS_ADJUSTMENT_CREDIT',
  CHALLENGE_ADJUST_DEBIT: 'CHALLENGE_LOSS_ADJUSTMENT_DEBIT',
};

const coinsOf = (movement: CoinMovement) => ({
  id: movement.id,
  amount: Number(movement.amount),
  balanceAfter: Number(movement.balanceAfter),
  movementType: COIN_TYPES[movement.type] ?? movement.type,
  sourceReferenceId: null,
  description: movement.description,
  createdDatetime: movement.createdAt,
  reversionOfId: movement.reversalOf,
  reversedByEntryId: null,
});

const livesOf = (movement: LifeMovement) => ({
  id: movement.id,
  quantity: movement.quantity,
  livesAfter: movement.livesAfter,
  movementType: LIFE_TYPES[movement.type] ?? movement.type,
  sourceReferenceId: null,
  description: null,
  createdDatetime: movement.createdAt,
  reversionOfId: null,
  reversedByEntryId: null,
});

const itemOf = (item: Item) => ({
  itemInstanceId: item.id,
  itemName: item.name,
  itemType: item.itemType,
  itemEffect: item.effect,
  status: item.status,
  createdDatetime: item.acquiredAt,
  applicableChallengeScope: item.challengeScope ?? 'ALL',
  usableInExams: item.usableInExams,
  ...(item.uses === null ? {} : { maxCharges: item.uses }),
  ...(item.remainingUses === null ? {} : { remainingUses: item.remainingUses }),
  durationMinutes: item.durationMinutes,
  expiresAt: null,
  equippedRow: null,
});

/** The monolith pages at 100; a student of one course stays far below this. */
const MAX_PAGES = 20;

function every<T>(monolith: Monolith, url: string): Observable<T[]> {
  const read = (page: number) => monolith.get<Page<T>>(url, { page, size: 100 });
  return read(0).pipe(
    expand(({ page, size, totalItems }) =>
      (page + 1) * size < totalItems && page + 1 < MAX_PAGES ? read(page + 1) : EMPTY,
    ),
    reduce((all: T[], { items }) => all.concat(items), []),
  );
}

const account = (cohort: string) => `/api/v1/economy/cohorts/${cohort}/accounts/me`;

interface Row {
  resource: 'COINS' | 'LIVES';
  coins: ReturnType<typeof coinsOf> | null;
  lives: ReturnType<typeof livesOf> | null;
  item: null;
  transactionRef: null;
}

const coinRow = (movement: CoinMovement): Row => ({
  resource: 'COINS',
  coins: coinsOf(movement),
  lives: null,
  item: null,
  transactionRef: null,
});
const lifeRow = (movement: LifeMovement): Row => ({
  resource: 'LIVES',
  coins: null,
  lives: livesOf(movement),
  item: null,
  transactionRef: null,
});

const when = (row: Row): string => (row.coins ?? row.lives)!.createdDatetime;
const amountOf = (row: Row): number => row.coins?.amount ?? row.lives!.quantity;

function inWindow(date: string, from: string | null, to: string | null): boolean {
  const at = Date.parse(date);
  return (!from || at >= Date.parse(from)) && (!to || at < Date.parse(to));
}

function pageOf<T>(rows: T[], query: { get(name: string): string | null }) {
  const page = Number(query.get('page') ?? 0);
  const size = Number(query.get('size') ?? 20);
  return {
    content: rows.slice(page * size, (page + 1) * size),
    page,
    size,
    totalElements: rows.length,
    totalPages: Math.ceil(rows.length / size),
  };
}

/** Both ledgers of the student as one list, newest first; the monolith keeps them apart. */
function ownRows(monolith: Monolith, cohort: string): Observable<Row[]> {
  return every<CoinMovement>(monolith, `${account(cohort)}/coin-movements`).pipe(
    concatMap(coins =>
      every<LifeMovement>(monolith, `${account(cohort)}/life-movements`).pipe(
        map(lives =>
          coins
            .map(coinRow)
            .concat(lives.map(lifeRow))
            .sort((a, b) => Date.parse(when(b)) - Date.parse(when(a))),
        ),
      ),
    ),
  );
}

const OLD = '/api/accounting/courses/:id/accounts/me';

export const ECONOMY_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: OLD,
    handle: ({ path }, monolith) =>
      monolith.get<Account>(account(path['id'])).pipe(
        map(a => ({
          availableBalance: Number(a.balance),
          totalBalance: Number(a.balance),
          // Without auctions nothing holds coins back.
          reservedBalance: 0,
          currentLives: a.lives,
          maxLives: a.maxLives,
          reservedLives: a.reservedLives,
          totalLivesLost: 0,
          isActive: a.status === 'OPEN',
        })),
      ),
  },
  {
    method: 'GET',
    path: `${OLD}/items`,
    handle: ({ path, query }, monolith) =>
      every<Item>(monolith, `${account(path['id'])}/items`).pipe(
        map(items => {
          const wanted = query.getAll('status');
          return {
            items: items
              .filter(item => !wanted || wanted.join(',').split(',').includes(item.status))
              .map(itemOf),
          };
        }),
      ),
  },
  {
    method: 'GET',
    path: `${OLD}/movements`,
    handle: ({ path, query }, monolith) =>
      ownRows(monolith, path['id']).pipe(
        map(rows => {
          const resources = query.getAll('resource');
          const types = query.getAll('movement_type');
          const direction = query.get('direction');
          return pageOf(
            rows.filter(
              row =>
                (!resources || resources.includes(row.resource)) &&
                (!types || types.includes((row.coins ?? row.lives)!.movementType)) &&
                (!direction || (direction === 'credit') === amountOf(row) > 0) &&
                inWindow(when(row), query.get('from'), query.get('to')),
            ),
            query,
          );
        }),
      ),
  },
  {
    method: 'GET',
    path: `${OLD}/coins-movements`,
    handle: ({ path, query }, monolith) =>
      every<CoinMovement>(monolith, `${account(path['id'])}/coin-movements`).pipe(
        map(all =>
          pageOf(
            all.filter(m => inWindow(m.createdAt, query.get('from'), query.get('to'))).map(coinsOf),
            query,
          ),
        ),
      ),
  },
  {
    method: 'GET',
    path: `${OLD}/lives-movements`,
    handle: ({ path, query }, monolith) =>
      every<LifeMovement>(monolith, `${account(path['id'])}/life-movements`).pipe(
        map(all =>
          pageOf(
            all.filter(m => inWindow(m.createdAt, query.get('from'), query.get('to'))).map(livesOf),
            query,
          ),
        ),
      ),
  },
  {
    // The monolith keeps no ledger of items.
    method: 'GET',
    path: `${OLD}/items-movements`,
    handle: ({ query }) => of(pageOf([], query)),
  },
  {
    // The monolith has no totals: they are added up from the two ledgers.
    method: 'GET',
    path: `${OLD}/economy-summary`,
    handle: ({ path, query }, monolith) =>
      monolith
        .get<Account>(account(path['id']))
        .pipe(
          concatMap(a =>
            ownRows(monolith, path['id']).pipe(
              map(rows => totals(a, rows, query.get('from'), query.get('to'))),
            ),
          ),
        ),
  },
];

function totals(a: Account, rows: Row[], from: string | null, to: string | null) {
  let earned = 0;
  let spent = 0;
  let livesLost = 0;
  const coins = new Map(rows.filter(r => r.coins).map(r => [r.coins!.id, r.coins!]));
  for (const row of rows.filter(r => inWindow(when(r), from, to))) {
    if (row.lives) {
      if (row.lives.movementType === 'CHALLENGE_DEDUCT') livesLost += 1;
      if (row.lives.movementType === 'CHALLENGE_LOSS_ADJUSTMENT_CREDIT') livesLost -= 1;
      continue;
    }
    const movement = row.coins!;
    // A reversal or a correction counts on the side of what it undoes.
    const undone = movement.reversionOfId ? coins.get(movement.reversionOfId) : undefined;
    const earns = undone
      ? undone.amount > 0
      : movement.amount > 0 || movement.movementType === 'CHALLENGE_ADJUSTMENT_DEBIT';
    if (earns) earned += movement.amount;
    else spent -= movement.amount;
  }
  return {
    totalBalance: Number(a.balance),
    reservedBalance: 0,
    availableBalance: Number(a.balance),
    coinsEarned: earned,
    coinsSpent: spent,
    livesLost,
    currentLives: a.lives,
    active: a.status === 'OPEN',
  };
}
