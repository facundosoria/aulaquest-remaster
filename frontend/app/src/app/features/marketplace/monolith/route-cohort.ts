import { ActivatedRoute } from '@angular/router';

/** The cohort of the course shell this page hangs from. */
export function routeCohort(route: ActivatedRoute): string {
  return route.snapshot.pathFromRoot
    .map(r => r.params['cohortId'] as string | undefined)
    .find(Boolean)!;
}
