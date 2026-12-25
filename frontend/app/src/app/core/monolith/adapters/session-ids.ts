/**
 * The theoretical screens type their ids as numbers and some call `Number()` on them; the monolith uses
 * UUIDs. One table per tab, kept in `sessionStorage` so a reload of an edit page still resolves.
 */
const KEY = 'aq.monolith.ids';

const read = (): string[] => {
  try {
    return JSON.parse(sessionStorage.getItem(KEY) ?? '[]') as string[];
  } catch {
    return [];
  }
};

export function numberFor(uuid: string): number {
  const all = read();
  let index = all.indexOf(uuid);
  if (index < 0) {
    index = all.push(uuid) - 1;
    sessionStorage.setItem(KEY, JSON.stringify(all));
  }
  return index + 1;
}

/** The UUID behind a number; the value itself when the table does not know it, so the monolith says 404. */
export function uuidFor(value: string | number): string {
  return read()[Number(value) - 1] ?? String(value);
}
