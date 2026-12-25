import { inject } from '@angular/core';
import { CanMatchFn } from '@angular/router';
import { defaultIfEmpty, map } from 'rxjs';

import { UserCapabilitiesService } from '../services/user-capabilities.service';

/**
 * `/admin/alerts` in the monolith: whoever may read alerts gets in, the professor included, who
 * cannot open the rest of the Backoffice. The page offers the thresholds only with the write code.
 */
export const monolithAlertsGuard: CanMatchFn = () => {
  const capabilities = inject(UserCapabilitiesService);
  return capabilities.ensureLoaded().pipe(
    defaultIfEmpty('error' as const),
    map(() => capabilities.has('backoffice.alerts.read')),
  );
};
