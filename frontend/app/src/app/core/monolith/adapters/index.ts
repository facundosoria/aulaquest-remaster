import type { AdapterRoute } from '../adapter';
import { COURSE_ROUTES } from './courses.adapter';

/** Every connected feature. A new adapter is one file and one line here. */
export const ADAPTER_ROUTES: readonly AdapterRoute[] = [...COURSE_ROUTES];
