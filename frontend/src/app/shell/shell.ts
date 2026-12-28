import { Component, computed, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Auth } from '../core/auth';
import { I18n, Key } from '../core/i18n';
import { PrefsMenus } from './prefs-menus';

interface NavItem { path: string; icon: string; label: Key; }

/** The application frame for logged-in users: glass sidebar, sticky top bar, the page in the middle. */
@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, MatButtonModule, MatIconModule, MatMenuModule,
    MatTooltipModule, PrefsMenus],
  template: `
    <div class="frame">
      <aside class="sidebar">
        <a class="brand" [routerLink]="auth.home()">
          <span class="logo-tile"><img class="brand-logo" src="logo.png" width="720" height="266" [alt]="i18n.t('app.name')" /></span>
          <small>{{ i18n.t('app.tagline') }}</small>
        </a>
        <nav>
          @for (item of nav(); track item.path) {
            <a class="nav-item" [routerLink]="item.path" routerLinkActive="active">
              <mat-icon>{{ item.icon }}</mat-icon>{{ i18n.t(item.label) }}
            </a>
          }
        </nav>
        <div class="spacer"></div>
        @if (auth.me()?.manufacturer; as m) {
          <div class="tenant-card">
            <small class="muted">{{ i18n.t('role.MANUFACTURER') }}</small>
            <strong>{{ m.businessName }}</strong>
          </div>
        }
      </aside>
      <div class="main">
        <header class="topbar">
          <div class="spacer"></div>
          <app-prefs-menus />
          <button mat-button class="user" [matMenuTriggerFor]="userMenu">
            <span class="avatar">{{ initial() }}</span>
            <span class="user-name">{{ auth.me()?.username }}</span>
            <mat-icon>expand_more</mat-icon>
          </button>
          <mat-menu #userMenu="matMenu" xPosition="before">
            <div class="menu-head">
              <strong>{{ auth.me()?.username }}</strong>
              <small class="muted">{{ i18n.t(auth.isAdmin() ? 'role.ADMIN' : 'role.MANUFACTURER') }}</small>
            </div>
            <button mat-menu-item (click)="logout()"><mat-icon>logout</mat-icon>{{ i18n.t('nav.logout') }}</button>
          </mat-menu>
        </header>
        <main><router-outlet /></main>
      </div>
    </div>`,
  styles: `
    .frame { display: grid; grid-template-columns: 264px 1fr; min-height: 100vh; }
    .sidebar {
      position: sticky; top: 0; height: 100vh; display: flex; flex-direction: column; gap: 8px; padding: 18px 14px;
      background: var(--app-glass); backdrop-filter: blur(18px) saturate(1.4);
      border-right: 1px solid var(--app-border);
    }
    .brand { display: grid; gap: 8px; text-decoration: none; color: inherit; padding: 0 0 12px; }
    .brand small { color: var(--app-muted); font-size: 11px; line-height: 1.3; text-align: center; }
    .logo-tile { border-radius: var(--app-radius-sm); background: var(--app-gradient); padding: 14px 18px;
      display: grid; place-items: center; box-shadow: var(--app-shadow-1); }
    nav { display: grid; gap: 4px; }
    .nav-item { display: flex; align-items: center; gap: 12px; padding: 10px 14px; border-radius: 999px;
      color: var(--app-text); text-decoration: none; font-weight: 500; font-size: 14px; }
    .nav-item:hover { background: var(--app-hover); }
    .nav-item.active { background: color-mix(in srgb, var(--mat-sys-primary) 14%, transparent); color: var(--mat-sys-primary); }
    .tenant-card { border: 1px solid var(--app-border); border-radius: var(--app-radius-sm); padding: 12px 14px;
      background: var(--app-card); display: grid; gap: 2px; font-size: 13px; }
    .main { min-width: 0; }
    .topbar { position: sticky; top: 0; z-index: 10; display: flex; align-items: center; gap: 4px; padding: 8px 20px;
      background: var(--app-glass); backdrop-filter: blur(16px) saturate(1.4); border-bottom: 1px solid var(--app-border); }
    .user { height: 44px; }
    .avatar { width: 30px; height: 30px; border-radius: 50%; background: var(--app-gradient); color: var(--app-on-gradient);
      display: inline-grid; place-items: center; font-weight: 600; margin-right: 8px; }
    .menu-head { padding: 10px 16px; display: grid; }
    @media (max-width: 900px) {
      .frame { grid-template-columns: 1fr; }
      .sidebar { position: static; height: auto; flex-direction: row; align-items: center; flex-wrap: wrap; }
      .brand { padding: 0; }
      .brand small { display: none; }
      .logo-tile { padding: 8px 12px; }
      .brand-logo { height: 36px; }
      nav { display: flex; }
      .tenant-card, .sidebar .spacer { display: none; }
      .user-name { display: none; }
    }
  `,
})
export class Shell {
  protected readonly auth = inject(Auth);
  protected readonly i18n = inject(I18n);
  private readonly router = inject(Router);

  protected readonly nav = computed<NavItem[]>(() => this.auth.isAdmin()
    ? [{ path: '/admin/clients', icon: 'group', label: 'nav.clients' }]
    : [{ path: '/app/products', icon: 'precision_manufacturing', label: 'nav.products' }]);

  protected readonly initial = computed(() => (this.auth.me()?.username ?? '?').charAt(0).toUpperCase());

  protected async logout(): Promise<void> {
    await this.auth.logout();
    await this.router.navigateByUrl('/login');
  }
}
