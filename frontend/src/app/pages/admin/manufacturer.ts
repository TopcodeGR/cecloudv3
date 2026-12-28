import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router, RouterLink } from '@angular/router';
import { Observable, firstValueFrom } from 'rxjs';
import { Api } from '../../core/api';
import { formatDateTime } from '../../core/format';
import { Notify } from '../../core/http';
import { I18n } from '../../core/i18n';
import { FieldDef, Manufacturer, ManufacturerSave, Page, Product, ProductListItem } from '../../core/models';
import { Dialogs } from '../../shared/dialogs';
import { ListPage } from '../../shared/list-page';
import { ManufacturerForm } from './manufacturer-form';
import { ProductDialog, ProductDialogData } from './product-dialog';
import { UserActions } from './user-actions';

/** The machines of one client, with search and paging. */
@Component({
  selector: 'app-admin-products',
  imports: [MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, MatPaginatorModule, MatProgressBarModule, RouterLink],
  template: `
    <section class="card">
      <div class="card-header">
        <h2><mat-icon>precision_manufacturing</mat-icon>{{ i18n.t('products.title') }}</h2>
        <button mat-flat-button class="btn-gradient" (click)="create()"><mat-icon>add</mat-icon>{{ i18n.t('products.new') }}</button>
      </div>
      <div class="filters">
        <mat-form-field appearance="outline" subscriptSizing="dynamic">
          <mat-icon matPrefix>search</mat-icon>
          <mat-label>{{ i18n.t('products.search') }}</mat-label>
          <input matInput (input)="search($any($event.target).value)" />
        </mat-form-field>
      </div>
      @if (loading()) { <mat-progress-bar mode="indeterminate" /> }
      <div class="table-wrap">
        <table class="data">
          <thead><tr><th>{{ i18n.t('products.name') }}</th><th>{{ i18n.t('products.legalAct') }}</th>
            <th class="num">{{ i18n.t('products.units') }}</th><th class="num">{{ i18n.t('products.documents') }}</th></tr></thead>
          <tbody>
            @for (p of items(); track p.id) {
              <tr class="link" tabindex="0" [routerLink]="['/admin/products', p.id]">
                <td><strong>{{ p.name }}</strong></td><td>{{ p.legalAct.name }}</td>
                <td class="num">{{ p.unitCount }}</td><td class="num">{{ p.documentCount }}</td>
              </tr>
            } @empty {
              @if (!loading()) { <tr><td colspan="4" class="empty">{{ i18n.t('products.empty') }}</td></tr> }
            }
          </tbody>
        </table>
      </div>
      <mat-paginator [length]="total()" [pageIndex]="page()" [pageSize]="size()" [pageSizeOptions]="[20, 50, 100]" (page)="onPage($event)" />
    </section>`,
})
export class AdminProductsList extends ListPage<ProductListItem> {
  readonly manufacturerId = input.required<number>();
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);

  protected fetch(q: string, page: number, size: number): Observable<Page<ProductListItem>> {
    return this.api.adminProducts(this.manufacturerId(), q, page, size);
  }

  protected async create(): Promise<void> {
    const ref = this.dialog.open<ProductDialog, ProductDialogData, Product>(ProductDialog,
      { data: { manufacturerId: this.manufacturerId(), product: null } });
    const p = await firstValueFrom(ref.afterClosed());
    if (p) void this.router.navigate(['/admin/products', p.id]);
  }
}

/** A client's business: details, logo and signature, declaration defaults, login, machines. */
@Component({
  selector: 'app-manufacturer',
  imports: [FormsModule, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, RouterLink, ManufacturerForm, AdminProductsList],
  template: `
    @if (m(); as m) {
      <div class="page">
        <div class="page-header">
          <div>
            <div class="crumbs"><a routerLink="/admin/clients">{{ i18n.t('clients.title') }}</a> /</div>
            <h1>{{ m.businessName }}</h1>
            <div class="sub">
              @if (m.username) { <span class="chip neutral">{{ m.username }}</span> }
              @if (m.termsAccepted) {
                <span class="chip ok">{{ m.termsAcceptedAt ? i18n.t('manufacturer.termsAcceptedOn', when(m.termsAcceptedAt)) : i18n.t('manufacturer.termsAccepted') }}</span>
              } @else { <span class="chip warn">{{ i18n.t('manufacturer.termsPending') }}</span> }
              @if (m.migrated) { <span class="chip neutral">{{ i18n.t('common.migrated') }}</span> }
            </div>
          </div>
          <div class="actions">
            @if (m.userId) {
              <button mat-stroked-button (click)="actions.resetPassword(m.userId)"><mat-icon>key</mat-icon>{{ i18n.t('user.resetPassword') }}</button>
              <button mat-stroked-button (click)="actions.deleteUser(m.userId, m.username ?? m.businessName)"><mat-icon>delete</mat-icon>{{ i18n.t('user.delete') }}</button>
            } @else {
              <button mat-stroked-button (click)="deleteProfile(m)"><mat-icon>delete</mat-icon>{{ i18n.t('manufacturer.deleteProfile') }}</button>
            }
          </div>
        </div>

        <app-admin-products [manufacturerId]="m.id" />

        <div class="two">
          <section class="card">
            <h2><mat-icon>storefront</mat-icon>{{ i18n.t('manufacturer.title') }}</h2>
            <app-manufacturer-form [value]="m" [action]="i18n.t('common.save')" [busy]="busy()" (save)="saveProfile($event)" />
          </section>
          <div>
            <section class="card">
              <h2><mat-icon>image</mat-icon>{{ i18n.t('manufacturer.images') }}</h2>
              <div class="images">
                @for (kind of kinds; track kind) {
                  <div class="image">
                    <div class="label">{{ i18n.t(kind === 'logo' ? 'manufacturer.logo' : 'manufacturer.signature') }}</div>
                    <div class="preview">
                      @if (kind === 'logo' ? m.hasLogo : m.hasSignature) {
                        <img [src]="api.imageUrl(m.id, kind, version())" [alt]="i18n.t(kind === 'logo' ? 'manufacturer.logo' : 'manufacturer.signature')" />
                      } @else { <span class="muted small">{{ i18n.t('manufacturer.noImage') }}</span> }
                    </div>
                    <div class="actions">
                      <button mat-stroked-button (click)="picker.click()"><mat-icon>upload</mat-icon>{{ i18n.t('common.upload') }}</button>
                      <input #picker type="file" accept="image/png,image/jpeg" hidden (change)="upload(kind, picker)" />
                      @if (kind === 'logo' ? m.hasLogo : m.hasSignature) {
                        <button mat-icon-button (click)="removeImage(kind)" [attr.aria-label]="i18n.t('common.delete')"><mat-icon>delete</mat-icon></button>
                      }
                    </div>
                  </div>
                }
              </div>
              <p class="muted small">{{ i18n.t('manufacturer.imageHint') }}</p>
            </section>
            <section class="card">
              <h2><mat-icon>edit_document</mat-icon>{{ i18n.t('defaults.title') }}</h2>
              <p class="muted small">{{ i18n.t('defaults.hint') }}</p>
              <form #df="ngForm" (ngSubmit)="df.valid && saveDefaults()">
                <mat-form-field appearance="outline">
                  <mat-label>{{ i18n.t('defaults.signaturePlace') }}</mat-label>
                  <input matInput name="signaturePlace" [(ngModel)]="signaturePlace" maxlength="255" />
                </mat-form-field>
                @for (f of fieldDefs(); track f.code) {
                  <mat-form-field appearance="outline">
                    <mat-label>{{ i18n.text(f.label) }}</mat-label>
                    @if (f.type === 'LONG_TEXT') {
                      <textarea matInput [name]="f.code" [(ngModel)]="defaults()[f.code]" rows="2" [attr.maxlength]="f.maxLength"></textarea>
                    } @else {
                      <input matInput [name]="f.code" [(ngModel)]="defaults()[f.code]" [attr.maxlength]="f.maxLength" />
                    }
                  </mat-form-field>
                }
                <div class="actions"><button mat-flat-button class="btn-gradient" type="submit">{{ i18n.t('common.save') }}</button></div>
              </form>
            </section>
          </div>
        </div>
      </div>
    }`,
  styles: `
    .sub { display: flex; gap: 8px; flex-wrap: wrap; margin-top: 8px; }
    .two { display: grid; grid-template-columns: minmax(0, 1.2fr) minmax(0, 1fr); gap: 20px; align-items: start; }
    @media (max-width: 1100px) { .two { grid-template-columns: 1fr; } }
    .images { display: grid; grid-template-columns: 1fr 1fr; gap: 16px; }
    .label { font-weight: 600; font-size: 13px; margin-bottom: 6px; }
    .preview { height: 110px; border: 1px dashed var(--app-border-strong); border-radius: var(--app-radius-sm);
      display: grid; place-items: center; background: var(--app-paper); overflow: hidden; margin-bottom: 8px; }
    .preview img { max-width: 100%; max-height: 100%; object-fit: contain; }
    .image .actions { justify-content: flex-start; }
  `,
})
export class ManufacturerPage {
  readonly id = input.required<string>();
  protected readonly i18n = inject(I18n);
  protected readonly api = inject(Api);
  protected readonly actions = inject(UserActions);
  private readonly notify = inject(Notify);
  private readonly dialogs = inject(Dialogs);
  private readonly router = inject(Router);
  protected readonly m = signal<Manufacturer | null>(null);
  protected readonly busy = signal(false);
  protected readonly version = signal(Date.now());
  protected readonly kinds = ['logo', 'signature'] as const;
  protected readonly fieldDefs = signal<FieldDef[]>([]);
  protected readonly defaults = signal<Record<string, string>>({});
  protected signaturePlace = '';
  private readonly numericId = computed(() => Number(this.id()));

  constructor() {
    this.api.declarationFields().subscribe(f => this.fieldDefs.set(f));
    effect(() => {
      const id = this.numericId();
      this.api.manufacturer(id).subscribe(m => this.m.set(m));
      this.api.defaults(id).subscribe(d => { this.signaturePlace = d.signaturePlace ?? ''; this.defaults.set({ ...d.fields }); });
    });
  }

  protected when(iso: string): string { return formatDateTime(iso, this.i18n.lang()); }

  protected saveProfile(body: ManufacturerSave): void {
    this.busy.set(true);
    this.api.updateManufacturer(this.numericId(), body).subscribe({
      next: m => { this.m.set(m); this.busy.set(false); this.notify.ok(this.i18n.t('common.saved')); },
      error: () => this.busy.set(false),
    });
  }

  protected upload(kind: 'logo' | 'signature', picker: HTMLInputElement): void {
    const file = picker.files?.[0];
    picker.value = '';
    if (!file) return;
    this.api.uploadImage(this.numericId(), kind, file).subscribe(() => this.imageChanged());
  }

  protected removeImage(kind: 'logo' | 'signature'): void {
    this.api.deleteImage(this.numericId(), kind).subscribe(() => this.imageChanged());
  }

  private imageChanged(): void {
    this.api.manufacturer(this.numericId()).subscribe(m => this.m.set(m));
    this.version.set(Date.now());
    this.notify.ok(this.i18n.t('common.saved'));
  }

  protected saveDefaults(): void {
    const fields = Object.fromEntries(Object.entries(this.defaults()).filter(([, v]) => v?.trim()).map(([k, v]) => [k, v.trim()]));
    this.api.saveDefaults(this.numericId(), { signaturePlace: this.signaturePlace.trim() || null, fields })
      .subscribe(() => this.notify.ok(this.i18n.t('common.saved')));
  }

  protected async deleteProfile(m: Manufacturer): Promise<void> {
    const ok = await this.dialogs.confirm({ title: this.i18n.t('manufacturer.deleteProfile'),
      message: this.i18n.t('manufacturer.deleteConfirm', m.businessName), action: this.i18n.t('common.delete'), danger: true });
    if (!ok) return;
    this.api.deleteManufacturer(m.id).subscribe(() => {
      this.notify.ok(this.i18n.t('common.deleted'));
      void this.router.navigateByUrl('/admin/clients');
    });
  }
}
