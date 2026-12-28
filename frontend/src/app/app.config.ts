import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, LOCALE_ID, inject, provideAppInitializer, provideBrowserGlobalErrorListeners } from '@angular/core';
import { registerLocaleData } from '@angular/common';
import localeEl from '@angular/common/locales/el';
import { MatIconRegistry } from '@angular/material/icon';
import { MAT_FORM_FIELD_DEFAULT_OPTIONS } from '@angular/material/form-field';
import { MatPaginatorIntl } from '@angular/material/paginator';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { effect } from '@angular/core';
import { routes } from './app.routes';
import { errorInterceptor, languageInterceptor } from './core/http';
import { I18n } from './core/i18n';
import { LocalizedPaginator } from './shared/list-page';

registerLocaleData(localeEl);

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    // same-origin cookies; Angular sends the XSRF-TOKEN cookie back as X-XSRF-TOKEN on writes
    provideHttpClient(withInterceptors([languageInterceptor, errorInterceptor])),
    { provide: LOCALE_ID, useValue: 'el' },
    { provide: MAT_FORM_FIELD_DEFAULT_OPTIONS, useValue: { appearance: 'outline' } },
    { provide: MatPaginatorIntl, useClass: LocalizedPaginator },
    provideAppInitializer(() => {
      inject(MatIconRegistry).setDefaultFontSetClass('material-symbols-outlined');
      const i18n = inject(I18n);
      const paginator = inject(MatPaginatorIntl) as LocalizedPaginator;
      effect(() => {
        document.documentElement.lang = i18n.lang();
        paginator.refresh();
      });
    }),
  ],
};
