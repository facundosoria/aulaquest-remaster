import { map } from 'rxjs';

import { camelToSnake, snakeToCamel, transformKeys } from '../../utils/case-converter.util';
import type { AdapterRoute } from '../adapter';

const SETTINGS = '/api/v1/administration/settings';

interface Setting {
  key: string;
  value: unknown;
  version: number;
}

/** The only value that is an object (SYS-05) travels in snake_case; the screens read camelCase. */
const forFront = (setting: Setting): Setting => ({
  ...setting,
  value: transformKeys(setting.value, snakeToCamel),
});

export const SETTING_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: '/api/backoffice/system-settings',
    handle: (_request, monolith) =>
      monolith.get<Setting[]>(SETTINGS).pipe(map(settings => settings.map(forFront))),
  },
  {
    method: 'PUT',
    path: '/api/backoffice/system-settings/:key',
    handle: ({ path, body }, monolith) =>
      monolith
        .put<Setting>(`${SETTINGS}/${encodeURIComponent(path['key'])}`, {
          value: transformKeys(body['value'], camelToSnake),
        })
        .pipe(map(forFront)),
  },
];
