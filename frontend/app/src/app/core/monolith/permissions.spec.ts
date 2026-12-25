import { describe, expect, it } from 'vitest';

import { frontPermissions } from './adapters/permissions';
import { missingInMonolith } from './hidden-capabilities';

describe('what the monolith lets the screens offer', () => {
  it('lets who manages every course activate it, and only who archives all of them archive', () => {
    expect(frontPermissions(['courses.cohorts.manage-all'])).toEqual([
      'course.cohort-management.write',
      'course.cohort-lifecycle.write',
    ]);
    expect(frontPermissions(['courses.cohorts.archive-all'])).toEqual([
      'course.cohort-archive.write',
    ]);
  });

  it('hides the report builder and the wallet of the ADMIN', () => {
    expect(missingInMonolith('useReportBuilder', ['ADMIN'])).toBe(true);
    expect(missingInMonolith('viewOwnWallet', ['ADMIN'])).toBe(true);
    expect(missingInMonolith('viewOwnWallet', ['STUDENT'])).toBe(false);
    expect(missingInMonolith('readAdministrativeAudit', ['ADMIN'])).toBe(false);
  });
});
