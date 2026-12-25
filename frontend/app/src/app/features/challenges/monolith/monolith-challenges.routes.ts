/** Screens that only exist when the app talks to the monolith; empty otherwise. */
import type { Routes } from '@angular/router';

import { permissionGuard } from '../../../core/guards/permission.guard';
import { MONOLITH } from '../../../core/monolith/monolith-mode';
import { cohortProfessorGuard } from '../../courses/data-access/cohort-professor.guard';

/** Children of the course (`/courses/:cohortId/...`); they go first, so they win over the old ones. */
export const MONOLITH_CHALLENGE_ROUTES: Routes = MONOLITH
  ? [
      {
        path: 'challenges-admin',
        title: 'Desafíos',
        canMatch: [permissionGuard('editRoadmap')],
        canActivate: [cohortProfessorGuard],
        loadComponent: () =>
          import('./challenges-admin-page.component').then(m => m.ChallengesAdminPageComponent),
      },
      // «Añadir a la sección → Desafío» of the course content.
      { path: 'general/sections/:sectionId/challenge/new', redirectTo: 'challenges-admin' },
      { path: 'general/challenge/new', redirectTo: 'challenges-admin' },
    ]
  : [];

/** Screens under `/roadmap`, before the old course editor and worlds. */
export const MONOLITH_ROADMAP_ROUTES: Routes = MONOLITH
  ? [
      { path: 'teacher/course/:id', pathMatch: 'full', redirectTo: 'teacher/course/:id/map' },
      {
        path: 'teacher/course/:id/map',
        title: 'Camino del curso',
        canMatch: [permissionGuard('editRoadmap')],
        loadComponent: () =>
          import('./path-editor-page.component').then(m => m.PathEditorPageComponent),
      },
      {
        path: 'play/:id',
        title: 'Camino del curso',
        loadComponent: () =>
          import('./student-path-page.component').then(m => m.StudentPathPageComponent),
      },
    ]
  : [];
