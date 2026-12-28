import { Component, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { Router } from '@angular/router';
import { Api } from '../core/api';
import { Auth } from '../core/auth';
import { I18n } from '../core/i18n';
import { Terms } from '../core/models';

/**
 * Terms of use (legacy: shown until accepted, every call answers 412 before that). The text is the HTML
 * document at TERMS_URL; Angular sanitises it when it is bound to [innerHTML].
 */
@Component({
  selector: 'app-terms',
  imports: [MatButtonModule, MatIconModule],
  template: `
    <div class="page narrow">
      <div class="page-header"><h1>{{ i18n.t('terms.title') }}</h1></div>
      <section class="card accent">
        @if (!terms()) {
          <p class="muted">{{ i18n.t('common.loading') }}</p>
        } @else if (!terms()!.html) {
          <div class="alert warn"><mat-icon>info</mat-icon>{{ i18n.t('terms.unavailable') }}</div>
        } @else {
          <p class="muted">{{ i18n.t('terms.intro') }}</p>
          <article class="terms" [innerHTML]="terms()!.html"></article>
        }
        <div class="actions">
          <button mat-button (click)="logout()">{{ i18n.t('nav.logout') }}</button>
          <!-- never record acceptance of a text the user could not read -->
          <button mat-flat-button class="btn-gradient" [disabled]="!terms()?.html || busy()" (click)="accept()">
            {{ i18n.t('terms.accept') }}</button>
        </div>
      </section>
    </div>`,
  styles: `
    .narrow { max-width: 860px; }
    .terms { max-height: 60vh; overflow: auto; border: 1px solid var(--app-border); border-radius: var(--app-radius-sm);
      padding: 16px 20px; margin-bottom: 16px; background: var(--app-input); line-height: 1.55; }
  `,
})
export class TermsPage {
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  private readonly auth = inject(Auth);
  private readonly router = inject(Router);
  protected readonly terms = signal<Terms | null>(null);
  protected readonly busy = signal(false);

  constructor() {
    this.api.terms().subscribe(t => {
      this.terms.set(t);
      if (t.accepted) {
        this.auth.termsAccepted();
        void this.router.navigateByUrl('/app/products');
      }
    });
  }

  protected accept(): void {
    this.busy.set(true);
    this.api.acceptTerms().subscribe({
      next: () => { this.auth.termsAccepted(); void this.router.navigateByUrl('/app/products'); },
      error: () => this.busy.set(false),
    });
  }

  protected async logout(): Promise<void> {
    await this.auth.logout();
    await this.router.navigateByUrl('/login');
  }
}
