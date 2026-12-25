import type { I18nPort } from '../i18n';

/** How a student without a name is listed. Adapter specs run without the dictionaries. */
export function studentNumberLabel(
  i18n: Pick<I18nPort, 't'> | null,
  studentNumber: string | null | undefined,
): string | undefined {
  if (!studentNumber) return undefined;
  return i18n
    ? i18n.t('courses.monolith.studentNumberLabel', { number: studentNumber })
    : `Legajo ${studentNumber}`;
}
