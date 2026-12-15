import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { TitleStrategy, provideRouter, withComponentInputBinding } from '@angular/router';
import { provideJTools } from '@jtools/web';
import { routes } from './app.routes';
import { TextTitleStrategy } from './shared/text-title';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    // HttpClient, and the page's presence: the server stops once its last page has gone
    provideJTools(),
    provideRouter(routes, withComponentInputBinding()),
    // the routes' titles are keys of the page's texts
    { provide: TitleStrategy, useExisting: TextTitleStrategy },
  ],
};
