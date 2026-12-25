import { Routes } from '@angular/router';

/** The student market of a course on the monolith: one page. */
export const MONOLITH_STORE_ROUTES: Routes = [
  {
    path: '',
    pathMatch: 'full',
    loadComponent: () =>
      import('./monolith-store-page.component').then(m => m.MonolithStorePageComponent),
  },
  { path: '**', redirectTo: '' },
];
