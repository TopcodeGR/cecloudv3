import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { Api } from '../../core/api';
import { I18n } from '../../core/i18n';
import { PublicUnit } from '../../core/models';
import { PrefsMenus } from '../../shell/prefs-menus';

/**
 * The page behind the QR code on a machine plate, no login. The address is the legacy one, so codes already
 * printed keep working: /public-ui/users/{userId}/machines/{machineId}/serial-numbers/{snId}.
 */
@Component({
  selector: 'app-public-unit',
  imports: [MatButtonModule, MatIconModule, PrefsMenus],
  template: `
    <div class="wrap">
      <header>
        <span class="logo-tile"><img class="brand-logo" src="logo.png" width="720" height="266" [alt]="i18n.t('app.name')" /></span>
        <app-prefs-menus />
      </header>
      @if (state() === 'notFound') {
        <section class="card"><div class="alert bad"><mat-icon>link_off</mat-icon>{{ i18n.t('public.notFound') }}</div></section>
      }
      @if (unit(); as u) {
        <section class="card hero">
          <small>{{ i18n.t('public.title') }}</small>
          <h1>{{ u.productName }}</h1>
          <div class="meta">
            @if (u.typeDesignation) { <span>{{ u.typeDesignation }}</span> }
            <span class="mono">SN: {{ u.serialNumber }}</span>
          </div>
        </section>
        <section class="card">
          <h2><mat-icon>verified_user</mat-icon>{{ i18n.t('public.declaration') }}</h2>
          @if (u.hasDeclaration) {
            <a mat-flat-button class="btn-gradient" [href]="declarationUrl()" target="_blank" rel="noopener">
              <mat-icon>picture_as_pdf</mat-icon>{{ i18n.t('common.download') }}</a>
          } @else { <p class="muted">{{ i18n.t('public.noDeclaration') }}</p> }
        </section>
        <section class="card">
          <h2><mat-icon>menu_book</mat-icon>{{ i18n.t('public.files') }}</h2>
          @for (g of u.groups; track g.categoryCode) {
            <h3>{{ i18n.text(g.label) }}</h3>
            <ul>
              @for (f of g.files; track f.id) {
                <li><a [href]="documentUrl(f.id)"><mat-icon>description</mat-icon>{{ f.filename }}</a></li>
              }
            </ul>
          } @empty { <p class="muted">{{ i18n.t('public.noFiles') }}</p> }
        </section>
      }
    </div>`,
  styles: `
    .wrap { max-width: 720px; margin: 0 auto; padding: 16px 16px 48px; }
    header { display: flex; justify-content: space-between; align-items: center; margin-bottom: 16px; }
    .logo-tile { border-radius: var(--app-radius-sm); background: var(--app-gradient); padding: 8px 14px; }
    .brand-logo { height: 40px; }
    .hero { background: var(--app-gradient); color: var(--app-on-gradient); border: none; }
    .hero h1 { margin: 4px 0 8px; font-size: 24px; line-height: 1.3; }
    .hero small { opacity: .85; }
    .meta { display: flex; gap: 16px; flex-wrap: wrap; opacity: .92; }
    h3 { font-size: 14px; margin: 16px 0 6px; color: var(--app-muted); }
    ul { list-style: none; margin: 0; padding: 0; display: grid; gap: 6px; }
    li a { display: flex; gap: 10px; align-items: center; padding: 10px 12px; border-radius: var(--app-radius-sm);
      border: 1px solid var(--app-border); text-decoration: none; word-break: break-word; }
    li a:hover { background: var(--app-hover); }
  `,
})
export class PublicUnitPage {
  readonly userId = input.required<string>();
  readonly machineId = input.required<string>();
  readonly snId = input.required<string>();
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  protected readonly unit = signal<PublicUnit | null>(null);
  protected readonly state = signal<'loading' | 'ok' | 'notFound'>('loading');
  private readonly ids = computed(() => ({ publicId: this.userId(), productId: Number(this.machineId()), unitId: Number(this.snId()) }));

  constructor() {
    effect(() => {
      const { publicId, productId, unitId } = this.ids();
      this.api.publicUnit(publicId, productId, unitId).subscribe({
        next: u => { this.unit.set(u); this.state.set('ok'); },
        error: () => this.state.set('notFound'),
      });
    });
  }

  protected declarationUrl(): string {
    const { publicId, productId, unitId } = this.ids();
    return this.api.publicDeclarationUrl(publicId, productId, unitId);
  }

  protected documentUrl(id: number): string {
    const { publicId, productId, unitId } = this.ids();
    return this.api.publicDocumentUrl(publicId, productId, unitId, id);
  }
}
