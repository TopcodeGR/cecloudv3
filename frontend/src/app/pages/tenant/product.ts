import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Router, RouterLink } from '@angular/router';
import { Api } from '../../core/api';
import { formatDate } from '../../core/format';
import { Notify } from '../../core/http';
import { I18n } from '../../core/i18n';
import { Product, Unit } from '../../core/models';
import { Dialogs } from '../../shared/dialogs';
import { TechnicalFileComponent } from '../../shared/technical-file';

/** A machine of the logged-in manufacturer: data (read only), serial numbers and declarations, technical file. */
@Component({
  selector: 'app-my-product',
  imports: [MatButtonModule, MatIconModule, MatTooltipModule, RouterLink, TechnicalFileComponent],
  template: `
    @if (p(); as p) {
      <div class="page">
        <div class="page-header">
          <div>
            <div class="crumbs"><a routerLink="/app/products">{{ i18n.t('products.mine') }}</a> /</div>
            <h1>{{ p.name }}</h1>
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
          <h2><mat-icon>pin</mat-icon>{{ i18n.t('units.title') }} <span class="chip neutral">{{ units().length }}</span></h2>
          <div class="table-wrap units">
            <table class="data">
              <thead><tr><th>{{ i18n.t('units.type') }}</th><th>{{ i18n.t('units.serial') }}</th>
                <th>{{ i18n.t('units.declaration') }}</th><th></th></tr></thead>
              <tbody>
                @for (u of units(); track u.id) {
                  <tr>
                    <td>{{ u.typeDesignation }}</td>
                    <td class="mono">{{ u.serialNumber }}</td>
                    <td>
                      @if (u.hasDeclaration) { <span class="chip ok">{{ i18n.t('units.issued', date(u.declarationIssueDate)) }}</span> }
                      @else { <span class="chip neutral">{{ i18n.t('units.noDeclaration') }}</span> }
                    </td>
                    <td class="icons"><div class="row-actions">
                      <button mat-icon-button (click)="editUnit(u)" [matTooltip]="i18n.t('units.edit')" [attr.aria-label]="i18n.t('units.edit')"><mat-icon>edit</mat-icon></button>
                      @if (u.hasDeclaration) {
                        <a mat-stroked-button [routerLink]="['/app/units', u.id, 'declaration']"><mat-icon>edit_document</mat-icon>{{ i18n.t('units.openDeclaration') }}</a>
                        <a mat-icon-button [href]="api.declarationPdfUrl(u.id)" [matTooltip]="i18n.t('declaration.pdf')" [attr.aria-label]="i18n.t('declaration.pdf')"><mat-icon>picture_as_pdf</mat-icon></a>
                      } @else {
                        <button mat-flat-button class="btn-gradient" (click)="createDeclaration(u)"><mat-icon>add</mat-icon>{{ i18n.t('units.createDeclaration') }}</button>
                      }
                    </div></td>
                  </tr>
                } @empty { <tr><td colspan="4" class="empty">{{ i18n.t('units.empty') }}</td></tr> }
              </tbody>
            </table>
          </div>
        </section>

        <app-technical-file scope="tenant" [productId]="p.id" />
      </div>
    }`,
  styles: `.units { max-height: 560px; overflow: auto; } .units thead th { position: sticky; top: 0; background: var(--app-card); z-index: 1; }`,
})
export class MyProductPage {
  readonly id = input.required<string>();
  protected readonly i18n = inject(I18n);
  protected readonly api = inject(Api);
  private readonly dialogs = inject(Dialogs);
  private readonly notify = inject(Notify);
  private readonly router = inject(Router);
  protected readonly p = signal<Product | null>(null);
  protected readonly units = signal<Unit[]>([]);
  private readonly numericId = computed(() => Number(this.id()));

  constructor() {
    effect(() => {
      const id = this.numericId();
      this.api.myProduct(id).subscribe(p => this.p.set(p));
      this.api.myUnits(id).subscribe(u => this.units.set(u));
    });
  }

  protected date(iso: string | null): string { return formatDate(iso); }

  /** Legacy "Αλλαγή τύπου και αριθμού σειράς". */
  protected async editUnit(u: Unit): Promise<void> {
    const v = await this.dialogs.prompt({ title: this.i18n.t('units.edit'), action: this.i18n.t('common.save'), fields: [
      { name: 'typeDesignation', label: this.i18n.t('units.type'), type: 'text', value: u.typeDesignation ?? '', required: false, maxLength: 1000 },
      { name: 'serialNumber', label: this.i18n.t('units.serial'), type: 'text', value: u.serialNumber, maxLength: 255 },
    ] });
    if (!v) return;
    this.api.updateUnit(u.id, v['serialNumber']!.trim(), v['typeDesignation']?.trim() || null).subscribe(saved => {
      this.units.update(list => list.map(x => (x.id === saved.id ? saved : x)));
      this.notify.ok(this.i18n.t('common.saved'));
    });
  }

  /** Created from the declaration defaults and dated today, then completed by the user (as in legacy). */
  protected createDeclaration(u: Unit): void {
    this.api.createDeclaration(u.id).subscribe(() => void this.router.navigate(['/app/units', u.id, 'declaration']));
  }
}
