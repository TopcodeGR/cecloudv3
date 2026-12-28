import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { Api } from '../../core/api';
import { formatDate } from '../../core/format';
import { Notify } from '../../core/http';
import { I18n } from '../../core/i18n';
import { Product, Unit } from '../../core/models';
import { Dialogs } from '../../shared/dialogs';
import { TechnicalFileComponent } from '../../shared/technical-file';
import { ProductDialog, ProductDialogData } from './product-dialog';

/** A machine-product as the administrator manages it: data, serial numbers (reserve, QR, PDF), technical file. */
@Component({
  selector: 'app-admin-product',
  imports: [MatButtonModule, MatIconModule, MatTooltipModule, RouterLink, TechnicalFileComponent],
  template: `
    @if (p(); as p) {
      <div class="page">
        <div class="page-header">
          <div>
            <div class="crumbs"><a routerLink="/admin/clients">{{ i18n.t('clients.title') }}</a> /
              <a [routerLink]="['/admin/manufacturers', p.manufacturerId]">{{ p.manufacturerName }}</a> /</div>
            <h1>{{ p.name }}</h1>
          </div>
          <div class="actions">
            <button mat-stroked-button (click)="edit(p)"><mat-icon>edit</mat-icon>{{ i18n.t('products.edit') }}</button>
            <button mat-stroked-button (click)="remove(p)"><mat-icon>delete</mat-icon>{{ i18n.t('products.delete') }}</button>
          </div>
        </div>

        <section class="card accent">
          <h2><mat-icon>info</mat-icon>{{ i18n.t('products.data') }}</h2>
          <dl class="kv">
            <dt>{{ i18n.t('products.legalAct') }}</dt><dd>{{ p.legalAct.name }}</dd>
            <dt>{{ i18n.t('products.standards') }}</dt><dd>{{ p.standards || i18n.t('common.none') }}</dd>
            <dt>{{ i18n.t('products.additionalLegislation') }}</dt><dd>{{ p.additionalLegislation || i18n.t('common.none') }}</dd>
          </dl>
        </section>

        <section class="card">
          <div class="card-header">
            <h2><mat-icon>pin</mat-icon>{{ i18n.t('units.title') }} <span class="chip neutral">{{ units().length }}</span></h2>
            <button mat-flat-button class="btn-gradient" (click)="reserve()"><mat-icon>add</mat-icon>{{ i18n.t('units.reserve') }}</button>
          </div>
          <div class="table-wrap units">
            <table class="data">
              <thead><tr><th>{{ i18n.t('units.serial') }}</th><th>{{ i18n.t('units.type') }}</th>
                <th>{{ i18n.t('units.declaration') }}</th><th></th></tr></thead>
              <tbody>
                @for (u of units(); track u.id) {
                  <tr>
                    <td class="mono">{{ u.serialNumber }}</td>
                    <td>{{ u.typeDesignation }}</td>
                    <td>
                      @if (u.hasDeclaration) { <span class="chip ok">{{ i18n.t('units.issued', date(u.declarationIssueDate)) }}</span> }
                      @else { <span class="chip neutral">{{ i18n.t('units.noDeclaration') }}</span> }
                    </td>
                    <td class="icons"><div class="row-actions">
                      <a mat-icon-button [href]="api.qrUrl(u.id)" download [matTooltip]="i18n.t('units.qr')" [attr.aria-label]="i18n.t('units.qr')"><mat-icon>qr_code_2</mat-icon></a>
                      @if (u.hasDeclaration) {
                        <a mat-icon-button [href]="api.adminDeclarationPdfUrl(u.id)" [matTooltip]="i18n.t('declaration.pdf')" [attr.aria-label]="i18n.t('declaration.pdf')"><mat-icon>picture_as_pdf</mat-icon></a>
                      }
                      <button mat-icon-button (click)="removeUnit(u)" [matTooltip]="i18n.t('common.delete')" [attr.aria-label]="i18n.t('common.delete')"><mat-icon>delete</mat-icon></button>
                    </div></td>
                  </tr>
                } @empty { <tr><td colspan="4" class="empty">{{ i18n.t('units.empty') }}</td></tr> }
              </tbody>
            </table>
          </div>
        </section>

        <app-technical-file scope="admin" [productId]="p.id" />
      </div>
    }`,
  styles: `.units { max-height: 520px; overflow: auto; } .units thead th { position: sticky; top: 0; background: var(--app-card); z-index: 1; }`,
})
export class AdminProductPage {
  readonly id = input.required<string>();
  protected readonly i18n = inject(I18n);
  protected readonly api = inject(Api);
  private readonly dialog = inject(MatDialog);
  private readonly dialogs = inject(Dialogs);
  private readonly notify = inject(Notify);
  private readonly router = inject(Router);
  protected readonly p = signal<Product | null>(null);
  protected readonly units = signal<Unit[]>([]);
  private readonly numericId = computed(() => Number(this.id()));

  constructor() {
    effect(() => {
      const id = this.numericId();
      this.api.adminProduct(id).subscribe(p => this.p.set(p));
      this.loadUnits(id);
    });
  }

  protected date(iso: string | null): string { return formatDate(iso); }

  private loadUnits(id = this.numericId()): void { this.api.adminUnits(id).subscribe(u => this.units.set(u)); }

  protected async edit(p: Product): Promise<void> {
    const ref = this.dialog.open<ProductDialog, ProductDialogData, Product>(ProductDialog, { data: { manufacturerId: p.manufacturerId, product: p } });
    const saved = await firstValueFrom(ref.afterClosed());
    if (saved) { this.p.set(saved); this.notify.ok(this.i18n.t('common.saved')); }
  }

  protected async remove(p: Product): Promise<void> {
    const ok = await this.dialogs.confirm({ title: this.i18n.t('products.delete'), message: this.i18n.t('products.deleteConfirm', p.name),
      action: this.i18n.t('common.delete'), danger: true });
    if (!ok) return;
    this.api.deleteProduct(p.id).subscribe(() => {
      this.notify.ok(this.i18n.t('common.deleted'));
      void this.router.navigate(['/admin/manufacturers', p.manufacturerId]);
    });
  }

  /** Legacy "Δέσμευση πολλαπλών σειριακών αριθμών": serial number and type start as the unit's id. */
  protected async reserve(): Promise<void> {
    const v = await this.dialogs.prompt({ title: this.i18n.t('units.reserve'), action: this.i18n.t('units.reserve'), fields: [
      { name: 'count', label: this.i18n.t('units.reserveCount'), type: 'number', value: '1', min: 1, max: 500 },
    ] });
    if (!v) return;
    this.api.reserveUnits(this.numericId(), Number(v['count'])).subscribe(created => {
      this.notify.ok(this.i18n.t('units.reserved', created.length));
      this.loadUnits();
    });
  }

  protected async removeUnit(u: Unit): Promise<void> {
    const ok = await this.dialogs.confirm({ title: this.i18n.t('common.confirmDelete'), message: this.i18n.t('units.deleteConfirm', u.serialNumber),
      action: this.i18n.t('common.delete'), danger: true });
    if (!ok) return;
    this.api.deleteUnit(u.id).subscribe(() => { this.notify.ok(this.i18n.t('common.deleted')); this.loadUnits(); });
  }
}
