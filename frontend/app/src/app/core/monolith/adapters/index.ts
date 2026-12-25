import type { AdapterRoute } from '../adapter';
import { AUTH_ROUTES } from './auth.adapter';
import { THEORY_BANK_ROUTES } from './theory-bank.adapter';
import { THEORY_ATTEMPT_ROUTES } from './theory-attempts.adapter';
import { COURSE_ROUTES } from './courses.adapter';
import { ATTEMPT_OPENING_ROUTES } from './attempt-opening.adapter';
import { TEACHER_REVIEW_ROUTES } from './teacher-review.adapter';
import { COURSE_ADMIN_ROUTES } from './course-admin.adapter';
import { ROADMAP_ROUTES } from './roadmap.adapter';
import { ECONOMY_ROUTES } from './economy.adapter';
import { CHALLENGE_ECONOMY_ROUTES } from './challenge-economy.adapter';
import { SECTION_ROUTES } from './sections.adapter';
import { GRADE_BREAKDOWN_ROUTES } from './grade-breakdown.adapter';

/** Every connected feature. A new adapter is one file and one line here. */
export const ADAPTER_ROUTES: readonly AdapterRoute[] = [
  ...AUTH_ROUTES,
  ...THEORY_BANK_ROUTES,
  ...THEORY_ATTEMPT_ROUTES,
  ...COURSE_ROUTES,
  ...ATTEMPT_OPENING_ROUTES,
  ...TEACHER_REVIEW_ROUTES,
  ...COURSE_ADMIN_ROUTES,
  ...ROADMAP_ROUTES,
  ...ECONOMY_ROUTES,
  ...CHALLENGE_ECONOMY_ROUTES,
  ...SECTION_ROUTES,
  ...GRADE_BREAKDOWN_ROUTES,
];
