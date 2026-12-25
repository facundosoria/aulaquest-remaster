import type { AdapterRoute } from '../adapter';
import { AUTH_ROUTES } from './auth.adapter';
import { THEORY_BANK_ROUTES } from './theory-bank.adapter';
import { THEORY_ATTEMPT_ROUTES } from './theory-attempts.adapter';
import { COURSE_ROUTES } from './courses.adapter';
import { COURSE_ADMIN_ROUTES } from './course-admin.adapter';
import { SECTION_ROUTES } from './sections.adapter';

/** Every connected feature. A new adapter is one file and one line here. */
export const ADAPTER_ROUTES: readonly AdapterRoute[] = [
  ...AUTH_ROUTES,
  ...THEORY_BANK_ROUTES,
  ...THEORY_ATTEMPT_ROUTES,
  ...COURSE_ROUTES,
  ...COURSE_ADMIN_ROUTES,
  ...SECTION_ROUTES,
];
