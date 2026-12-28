import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatTooltipModule } from '@angular/material/tooltip';
import { I18n } from '../core/i18n';
import { Theme, ThemeChoice } from '../core/theme';

/** Language (Ελληνικά / English) and theme (light / dark / system) menus: top bar, login and public pages. */
@Component({
  selector: 'app-prefs-menus',
  imports: [MatButtonModule, MatIconModule, MatMenuModule, MatTooltipModule],
  template: `
    <button mat-icon-button [matMenuTriggerFor]="langMenu" [matTooltip]="i18n.t('nav.language')"
            [attr.aria-label]="i18n.t('nav.language')"><mat-icon>translate</mat-icon></button>
    <mat-menu #langMenu="matMenu">
      <button mat-menu-item (click)="i18n.set('el')" [class.on]="i18n.lang() === 'el'">Ελληνικά</button>
      <button mat-menu-item (click)="i18n.set('en')" [class.on]="i18n.lang() === 'en'">English</button>
    </mat-menu>
    <button mat-icon-button [matMenuTriggerFor]="themeMenu" [matTooltip]="i18n.t('nav.theme')"
            [attr.aria-label]="i18n.t('nav.theme')"><mat-icon>{{ icon() }}</mat-icon></button>
    <mat-menu #themeMenu="matMenu">
      @for (c of choices; track c.value) {
        <button mat-menu-item (click)="theme.set(c.value)" [class.on]="theme.choice() === c.value">
          <mat-icon>{{ c.icon }}</mat-icon>{{ i18n.t(c.label) }}
        </button>
      }
    </mat-menu>`,
  styles: `:host { display: inline-flex; gap: 2px; } .on { font-weight: 700; }`,
})
export class PrefsMenus {
  protected readonly i18n = inject(I18n);
  protected readonly theme = inject(Theme);
  protected readonly choices: { value: ThemeChoice; icon: string; label: 'theme.light' | 'theme.dark' | 'theme.system' }[] = [
    { value: 'light', icon: 'light_mode', label: 'theme.light' },
    { value: 'dark', icon: 'dark_mode', label: 'theme.dark' },
    { value: 'system', icon: 'contrast', label: 'theme.system' },
  ];

  protected icon(): string {
    return this.choices.find(c => c.value === this.theme.choice())?.icon ?? 'contrast';
  }
}
