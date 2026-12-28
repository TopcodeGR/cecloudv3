import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { I18n } from '../core/i18n';

@Component({
  selector: 'app-not-found',
  imports: [MatButtonModule, RouterLink],
  template: `
    <div class="page center">
      <p class="code">404</p>
      <h1>{{ i18n.t('notFound.title') }}</h1>
      <a mat-flat-button class="btn-gradient" routerLink="/">{{ i18n.t('notFound.home') }}</a>
    </div>`,
  styles: `.center { text-align: center; padding-top: 18vh; } .code { font-size: 64px; font-weight: 700; margin: 0;
    background: var(--app-gradient); -webkit-background-clip: text; background-clip: text; color: transparent; }`,
})
export class NotFoundPage {
  protected readonly i18n = inject(I18n);
}
