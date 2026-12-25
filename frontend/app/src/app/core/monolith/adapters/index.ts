import type { AdapterRoute } from '../adapter';
import { COURSE_ROUTES } from './courses.adapter';
import { COURSE_ADMIN_ROUTES } from './course-admin.adapter';
import { SECTION_ROUTES } from './sections.adapter';

/** Every connected feature. A new adapter is one file and one line here. */
export const ADAPTER_ROUTES: readonly AdapterRoute[] = [
  ...COURSE_ROUTES,
  ...COURSE_ADMIN_ROUTES,
  ...SECTION_ROUTES,
];
