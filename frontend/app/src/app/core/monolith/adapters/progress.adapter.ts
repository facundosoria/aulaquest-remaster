import { map } from 'rxjs';

import type { AdapterRoute } from '../adapter';

/** The part of `StudentRoadmapResponse` that says how far the student is. */
export interface StudentRoadmap {
  xp: { total: number };
  level: {
    level: number;
    xpRequired: number;
    nextLevelXp: number | null;
    xpToNextLevel: number | null;
    maxLevel: boolean;
  };
}

export const PROGRESS_ROUTES: readonly AdapterRoute[] = [
  {
    method: 'GET',
    path: '/api/roadmap/courses/:id/students/me/level',
    handle: ({ path }, monolith) =>
      monolith.get<StudentRoadmap>(`/api/v1/roadmap/cohorts/${path['id']}/roadmap/me`).pipe(
        map(({ xp, level }) => ({
          data: {
            level: level.level,
            totalXp: xp.total,
            currentLevelXp: level.xpRequired,
            nextLevelXp: level.nextLevelXp,
            xpToNextLevel: level.xpToNextLevel,
            maxLevel: level.maxLevel,
          },
        })),
      ),
  },
];
