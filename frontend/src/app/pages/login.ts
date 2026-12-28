import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router } from '@angular/router';
import { Auth } from '../core/auth';
import { I18n } from '../core/i18n';
import { PrefsMenus } from '../shell/prefs-menus';

@Component({
  selector: 'app-login',
  imports: [FormsModule, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, MatProgressBarModule, PrefsMenus],
  template: `
    <div class="split">
      <section class="hero">
        <div class="hero-inner">
          <img class="brand-logo" src="logo.png" width="720" height="266" [alt]="i18n.t('app.name')" />
          <h1>{{ i18n.t('login.hero') }}</h1>
          <ul>
            <li><mat-icon>gavel</mat-icon>{{ i18n.t('login.point1') }}</li>
            <li><mat-icon>lock</mat-icon>{{ i18n.t('login.point2') }}</li>
            <li><mat-icon>qr_code_2</mat-icon>{{ i18n.t('login.point3') }}</li>
          </ul>
        </div>
      </section>
      <section class="side">
        <div class="prefs"><app-prefs-menus /></div>
        <form class="login-card" #f="ngForm" (ngSubmit)="f.valid && submit()">
          @if (busy()) { <mat-progress-bar mode="indeterminate" /> }
          <h2>{{ i18n.t('login.title') }}</h2>
          <mat-form-field appearance="outline">
            <mat-label>{{ i18n.t('login.username') }}</mat-label>
            <input matInput name="username" [(ngModel)]="username" required autocomplete="username" maxlength="250" />
            <mat-icon matPrefix>person</mat-icon>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>{{ i18n.t('login.password') }}</mat-label>
            <input matInput name="password" [(ngModel)]="password" required [type]="show() ? 'text' : 'password'"
                   autocomplete="current-password" maxlength="200" />
            <mat-icon matPrefix>key</mat-icon>
            <button mat-icon-button matSuffix type="button" (click)="show.set(!show())"
                    [attr.aria-label]="i18n.t('login.password')"><mat-icon>{{ show() ? 'visibility_off' : 'visibility' }}</mat-icon></button>
          </mat-form-field>
          <button mat-flat-button class="btn-gradient submit" type="submit" [disabled]="busy()">{{ i18n.t('login.submit') }}</button>
        </form>
      </section>
    </div>`,
  styles: `
    .split { display: grid; grid-template-columns: 1.1fr 1fr; min-height: 100vh; }
    .hero { background: var(--app-gradient); color: var(--app-on-gradient); display: grid; place-items: center; padding: 48px;
      position: relative; overflow: hidden; }
    .hero::after { content: ''; position: absolute; inset: auto -120px -160px auto; width: 420px; height: 420px; border-radius: 50%;
      border: 56px solid rgb(255 213 84 / 18%); }
    .hero-inner { max-width: 520px; position: relative; z-index: 1; }
    .brand-logo { width: min(320px, 80%); margin-bottom: 40px; }
    h1 { font-size: 32px; line-height: 1.25; font-weight: 650; margin: 0 0 28px; }
    ul { list-style: none; padding: 0; margin: 0; display: grid; gap: 12px; }
    li { display: flex; gap: 12px; align-items: center; padding: 14px 16px; border-radius: 14px; font-size: 15px;
      background: rgb(255 255 255 / 10%); border: 1px solid rgb(255 255 255 / 18%); backdrop-filter: blur(8px); }
    li mat-icon { color: var(--app-accent); flex: none; }
    .side { display: grid; place-items: center; padding: 32px; position: relative; }
    .prefs { position: absolute; top: 16px; right: 16px; }
    .login-card { width: min(400px, 100%); background: var(--app-card-raised); border-radius: 28px; padding: 32px;
      box-shadow: var(--app-shadow-3), inset 0 1px 0 var(--app-highlight); border: 1px solid var(--app-border);
      display: grid; gap: 4px; overflow: hidden; position: relative; }
    mat-progress-bar { position: absolute; top: 0; left: 0; right: 0; }
    h2 { margin: 0 0 16px; font-size: 24px; }
    .submit { height: 48px; margin-top: 8px; }
    @media (max-width: 860px) { .split { grid-template-columns: 1fr; } .hero { padding: 32px 24px; } h1 { font-size: 24px; } }
  `,
})
export class LoginPage {
  protected readonly i18n = inject(I18n);
  private readonly auth = inject(Auth);
  private readonly router = inject(Router);
  protected username = '';
  protected password = '';
  protected readonly busy = signal(false);
  protected readonly show = signal(false);

  protected async submit(): Promise<void> {
    this.busy.set(true);
    try {
      const me = await this.auth.login(this.username.trim(), this.password);
      await this.router.navigateByUrl(this.auth.home(me));
    } catch {
      this.password = '';
    } finally {
      this.busy.set(false);
    }
  }
}
