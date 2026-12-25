import { CsvImportRowError } from './csv-import.models';

/**
 * Texts the backend sends for a rejected roster row (`StudentRosterProcessingService` of
 * tpi-course). They come in English and with no `code`, so they are never shown: each one picks a
 * translated key instead.
 */
const KNOWN_ROW_MESSAGES: readonly (readonly [prefix: string, key: string])[] = [
  ['The row must contain exactly one', 'courses.csvSummary.rowErrors.columnCount'],
  ['institutional_email is required', 'courses.csvSummary.rowErrors.emailRequired'],
  ['institutional_email must be a valid email', 'courses.csvSummary.rowErrors.emailInvalid'],
  ['The student is already enrolled', 'courses.csvSummary.rowErrors.alreadyEnrolled'],
  ['The student appears more than once', 'courses.csvSummary.rowErrors.duplicated'],
  ['The cohort would exceed the maximum', 'courses.csvSummary.rowErrors.capacity'],
];

/** Codes the monolith sends for a rejected row. Its roster has four columns, not one. */
const MONOLITH_CODES: Readonly<Record<string, string>> = {
  COLUMN_COUNT: 'courses.csvSummary.rowErrors.headerColumnCount',
  FORMULA: 'courses.csvSummary.rowErrors.formula',
  INVALID_CHARACTER: 'courses.csvSummary.rowErrors.invalidCharacter',
  REQUIRED: 'courses.csvSummary.rowErrors.required',
  TOO_LONG: 'courses.csvSummary.rowErrors.tooLong',
  DUPLICATE: 'courses.csvSummary.rowErrors.duplicated',
  ALREADY_IN_ROSTER: 'courses.csvSummary.rowErrors.alreadyInRoster',
  // These come from the check of the account, in lower case.
  invalid_email: 'courses.csvSummary.rowErrors.emailInvalid',
  domain_not_allowed: 'courses.csvSummary.rowErrors.domainNotAllowed',
  invalid_name: 'courses.csvSummary.rowErrors.nameInvalid',
};

/**
 * i18n key that explains why a roster row was skipped. Falls back to the field the backend
 * reported, and then to a generic text, so an unknown reason still reads in the user's language.
 *
 * @param error a skipped row of the import summary
 * @returns the key to translate
 */
export function csvRowErrorKey(error: Pick<CsvImportRowError, 'field' | 'message'>): string {
  const message = error.message.trim();
  const known = KNOWN_ROW_MESSAGES.find(([prefix]) => message.startsWith(prefix));
  if (known) return known[1];
  if (Object.hasOwn(MONOLITH_CODES, message)) return MONOLITH_CODES[message];
  if (error.field === 'institutional_email') return 'courses.csvSummary.rowErrors.emailInvalid';
  return 'courses.csvSummary.rowErrors.generic';
}
