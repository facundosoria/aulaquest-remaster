/**
 * Permission of the monolith -> codes of the old services that `PermissionsService` asks for.
 * The only translation table: a permission that is not here grants nothing. A connected screen whose
 * buttons are missing usually needs a line here.
 */
const CODES: Readonly<Record<string, readonly string[]>> = {
  'identity.accounts.read': ['users.users.read'],
  'identity.accounts.invite': ['users.users.write', 'users.whitelist.write'],
  'identity.accounts.create': ['users.users.create'],
  'reporting.alerts.read': ['backoffice.alerts.read'],
  'reporting.alerts.manage': ['backoffice.alerts.write'],
  'courses.course-bases.write': ['course.course-base.write'],
  'courses.cohorts.read': ['course.cohort.read'],
  'courses.cohorts.read-all': ['course.cohort-scope.read'],
  'courses.cohorts.create': ['course.cohort-creation.write'],
  'courses.cohorts.write': ['course.cohort.write', 'course.cohort.configure'],
  'courses.cohorts.manage-all': ['course.cohort-management.write', 'course.cohort-lifecycle.write'],
  'courses.cohorts.archive-all': ['course.cohort-archive.write'],
  'courses.cohorts.write-all': ['course.cohort-content.write'],
  'courses.contents.read': ['course.content.read'],
  'courses.contents.write': [
    'course.content.write',
    'course.section-settings.write',
    'course.content-repository.write',
  ],
  'courses.enrollments.self': ['course.enrollment.self'],
  'theoretical.attempts.self': [
    'theoretical-challenge.attempt.write',
    'theoretical-challenge.attempt.read',
  ],
  'theoretical.attempts.grade': [
    'theoretical-challenge.correction.read',
    'theoretical-challenge.correction.write',
  ],
  'theoretical.questions.read': ['theoretical-challenge.item.read'],
  'theoretical.questions.write': ['theoretical-challenge.item.write'],
  'theoretical.compositions.read': ['theoretical-challenge.content.read'],
  'theoretical.compositions.write': ['theoretical-challenge.content.write'],
  'challenges.challenges.read': ['engine-challenge.challenge.read'],
  'challenges.attempts.self': ['engine-challenge.my-attempt.read'],
  'roadmap.roadmaps.write': ['roadmap.graph.write'],
  'roadmap.progress.self': ['roadmap.student-progress.write'],
  'administration.parameters.read': ['backoffice.parameter.read'],
  'administration.parameters.write': ['backoffice.parameters.write'],
  'administration.settings.write': ['backoffice.settings.write'],
  'market.offers.read': ['market.catalog-management.read'],
  'market.offers.write': ['market.offer.write'],
  'reporting.reports.read': ['backoffice.reports.read'],
};

export function frontPermissions(permissions: readonly string[]): string[] {
  return permissions.flatMap(permission =>
    Object.hasOwn(CODES, permission) ? CODES[permission] : [],
  );
}
