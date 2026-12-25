/**
 * What the screens offer and the monolith does not have. Apart from `PermissionsService` so that it
 * is tested without building in monolith mode.
 */
export function missingInMonolith(capability: string, roles: readonly string[]): boolean {
  // The personal assistant key, hidden so it is never asked for; the report builder.
  if (capability === 'manageOwnAssistantKey' || capability === 'useReportBuilder') return true;
  // The ADMIN may enroll but has no wallet (`economy.accounts.self` is the student's).
  return capability === 'viewOwnWallet' && roles.includes('ADMIN');
}
