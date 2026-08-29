import { Routes } from '@angular/router';
import { ConsolePage } from './pages/console';

/**
 * Client routes deliberately avoid every namespace the backend owns
 * (/api, /workflow, /workspace, /requirement, /userstory). A @RequestMapping
 * always beats a resource handler, so a client route sharing a prefix with a
 * controller can never reach the SPA — /workflow/start used to return 405
 * because it matched the controller's POST mapping.
 */
export const routes: Routes = [
  { path: '', redirectTo: 'console', pathMatch: 'full' },
  { path: 'console', component: ConsolePage },

  { path: 'workspaces',     loadComponent: () => import('./pages/spaces').then(m => m.SpacesPage) },
  { path: 'workspaces/:id', loadComponent: () => import('./pages/space').then(m => m.SpacePage) },
  { path: 'agents',         loadComponent: () => import('./pages/agents').then(m => m.AgentsPage) },
  { path: 'run',            loadComponent: () => import('./pages/newrun').then(m => m.NewRunPage) },
  { path: 'runs',           loadComponent: () => import('./pages/runs').then(m => m.RunsPage) },
  { path: 'devops',         loadComponent: () => import('./pages/devops').then(m => m.DevOpsPage) },

  // Bookmarks from earlier revisions of this app.
  { path: 'dashboard',        redirectTo: 'console' },
  { path: 'about',            redirectTo: 'console' },
  { path: 'workspaces/create', redirectTo: 'workspaces' },

  { path: '**', redirectTo: 'console' },
];
