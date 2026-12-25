import type { AdapterRoute } from '../adapter';
import { AUTH_ROUTES } from './auth.adapter';
import { NOTIFICATION_ROUTES } from './notifications.adapter';
import { THEORY_BANK_ROUTES } from './theory-bank.adapter';
import { THEORY_ATTEMPT_ROUTES } from './theory-attempts.adapter';
import { SETTING_ROUTES } from './settings.adapter';
import { TERMS_ROUTES } from './terms.adapter';
import { COURSE_ROUTES } from './courses.adapter';
import { ATTEMPT_OPENING_ROUTES } from './attempt-opening.adapter';
import { TEACHER_REVIEW_ROUTES } from './teacher-review.adapter';
import { COURSE_ADMIN_ROUTES } from './course-admin.adapter';
import { ROADMAP_ROUTES } from './roadmap.adapter';
import { ECONOMY_ROUTES } from './economy.adapter';
import { REPORTING_ROUTES } from './reporting.adapter';
import { PROGRESS_ROUTES } from './progress.adapter';
import { CHALLENGE_ECONOMY_ROUTES } from './challenge-economy.adapter';
import { SECTION_ROUTES } from './sections.adapter';
import { GRADE_BREAKDOWN_ROUTES } from './grade-breakdown.adapter';
import { COMMUNITY_ROUTES } from './community.adapter';
import { ALERT_ROUTES } from './alerts.adapter';
import { STUDENT_NAME_ROUTES } from './student-names.adapter';
import { ROSTER_ROUTES } from './roster.adapter';
import { ENROLLMENT_ROUTES } from './enrollments.adapter';

/** Every connected feature. A new adapter is one file and one line here. */
export const ADAPTER_ROUTES: readonly AdapterRoute[] = [
  ...AUTH_ROUTES,
  ...NOTIFICATION_ROUTES,
  ...THEORY_BANK_ROUTES,
  ...THEORY_ATTEMPT_ROUTES,
  ...SETTING_ROUTES,
  ...TERMS_ROUTES,
  ...COURSE_ROUTES,
  ...ATTEMPT_OPENING_ROUTES,
  ...TEACHER_REVIEW_ROUTES,
  ...COURSE_ADMIN_ROUTES,
  ...ROADMAP_ROUTES,
  ...ECONOMY_ROUTES,
  ...REPORTING_ROUTES,
  ...PROGRESS_ROUTES,
  ...CHALLENGE_ECONOMY_ROUTES,
  ...SECTION_ROUTES,
  ...GRADE_BREAKDOWN_ROUTES,
  ...COMMUNITY_ROUTES,
  ...ALERT_ROUTES,
  ...STUDENT_NAME_ROUTES,
  ...ROSTER_ROUTES,
  ...ENROLLMENT_ROUTES,
];
