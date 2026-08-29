import { bootstrapApplication } from '@angular/platform-browser';
import { provideAnimations } from '@angular/platform-browser/animations';
import { provideRouter, withInMemoryScrolling } from '@angular/router';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { AppShell } from './app/shell';
import { routes } from './app/app.routes';
import { operatorHeader } from './app/core/session';

bootstrapApplication(AppShell, {
  providers: [
    provideRouter(routes, withInMemoryScrolling({ scrollPositionRestoration: 'top' })),
    provideAnimations(),
    // Every API call carries the operator handle so the backend can route to
    // that operator's database and workspace tree.
    provideHttpClient(withInterceptors([operatorHeader])),
  ],
}).catch(err => console.error(err));
