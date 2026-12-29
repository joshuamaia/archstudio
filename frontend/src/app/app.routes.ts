import { Routes } from '@angular/router';
import { unsavedChanges } from './features/designer/unsaved-changes';

export const routes: Routes = [
  {
    path: '',
    loadComponent: () => import('./layout/shell').then((m) => m.Shell),
    children: [
      {
        path: '',
        pathMatch: 'full',
        loadComponent: () => import('./features/dashboard/dashboard').then((m) => m.DashboardPage),
      },
      {
        path: 'projects',
        loadComponent: () => import('./features/projects/projects').then((m) => m.ProjectsPage),
      },
      {
        path: 'templates',
        loadComponent: () => import('./features/templates/templates').then((m) => m.TemplatesPage),
      },
      {
        path: 'catalog',
        loadComponent: () => import('./features/catalog/catalog').then((m) => m.CatalogPage),
      },
      {
        path: 'settings',
        loadComponent: () => import('./features/settings/settings').then((m) => m.SettingsPage),
      },
      {
        path: 'projects/:projectId',
        loadComponent: () => import('./layout/project-shell').then((m) => m.ProjectShell),
        children: [
          { path: '', pathMatch: 'full', redirectTo: 'designer' },
          {
            path: 'designer',
            canDeactivate: [unsavedChanges],
            loadComponent: () => import('./features/designer/designer').then((m) => m.DesignerPage),
          },
          {
            path: 'analysis',
            loadComponent: () => import('./features/analysis/analysis').then((m) => m.AnalysisPage),
          },
          {
            path: 'score',
            loadComponent: () => import('./features/scoring/score').then((m) => m.ScorePage),
          },
          {
            path: 'capacity',
            loadComponent: () => import('./features/capacity/capacity').then((m) => m.CapacityPage),
          },
          {
            path: 'simulation',
            loadComponent: () =>
              import('./features/simulation/simulation').then((m) => m.SimulationPage),
          },
          {
            path: 'resilience',
            loadComponent: () =>
              import('./features/resilience/resilience').then((m) => m.ResiliencePage),
          },
          {
            path: 'governance',
            loadComponent: () =>
              import('./features/governance/governance').then((m) => m.GovernancePage),
          },
          {
            path: 'advisor',
            loadComponent: () => import('./features/advisor/advisor').then((m) => m.AdvisorPage),
          },
          {
            path: 'versions',
            loadComponent: () =>
              import('./features/versioning/versions').then((m) => m.VersionsPage),
          },
          {
            path: 'decisions',
            loadComponent: () =>
              import('./features/decisions/decisions').then((m) => m.DecisionsPage),
          },
          {
            path: 'costs',
            loadComponent: () => import('./features/costs/costs').then((m) => m.CostsPage),
          },
          {
            path: 'code',
            loadComponent: () => import('./features/exchange/code').then((m) => m.CodePage),
          },
        ],
      },
      { path: '**', loadComponent: () => import('./layout/not-found').then((m) => m.NotFoundPage) },
    ],
  },
];
