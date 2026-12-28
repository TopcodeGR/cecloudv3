import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { Api } from '../../core/api';
import { I18n } from '../../core/i18n';
import { LegalAct, Product, ProductSave } from '../../core/models';

export interface ProductDialogData { manufacturerId: number; product: Product | null; }

/** Add / edit a machine-product (legacy "Προσθήκη μηχανήματος/ προϊόντος", "Επεξεργασία δεδομένων μηχανήματος"). */
@Component({
  selector: 'app-product-dialog',
  imports: [FormsModule, MatButtonModule, MatDialogModule, MatFormFieldModule, MatInputModule, MatSelectModule],
  template: `
    <form #f="ngForm" (ngSubmit)="f.valid && submit()">
      <h2 mat-dialog-title>{{ i18n.t(data.product ? 'products.edit' : 'products.new') }}</h2>
      <mat-dialog-content class="fields">
        <mat-form-field appearance="outline">
          <mat-label>{{ i18n.t('products.name') }}</mat-label>
          <input matInput name="name" [(ngModel)]="model.name" required maxlength="255" />
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>{{ i18n.t('products.legalAct') }}</mat-label>
          <mat-select name="legalActCode" [(ngModel)]="model.legalActCode" required>
            @for (a of acts(); track a.code) {
              <mat-option [value]="a.code">{{ a.name }}</mat-option>
            }
          </mat-select>
          @if (selectedNotInForce()) { <mat-hint class="warn">{{ i18n.t('products.notInForce') }}</mat-hint> }
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>{{ i18n.t('products.standards') }}</mat-label>
          <textarea matInput name="standards" [(ngModel)]="model.standards" rows="4" maxlength="2000"></textarea>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>{{ i18n.t('products.additionalLegislation') }}</mat-label>
          <textarea matInput name="additionalLegislation" [(ngModel)]="model.additionalLegislation" rows="2" maxlength="1000"></textarea>
        </mat-form-field>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>{{ i18n.t('common.cancel') }}</button>
        <button mat-flat-button class="btn-gradient" type="submit" [disabled]="f.invalid || busy()">{{ i18n.t('common.save') }}</button>
      </mat-dialog-actions>
    </form>`,
  styles: `.fields { display: grid; gap: 6px; width: min(560px, 82vw); padding-top: 8px !important; }
    .warn { color: var(--warn-fg); }`,
})
export class ProductDialog {
  protected readonly data = inject<ProductDialogData>(MAT_DIALOG_DATA);
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  private readonly ref = inject(MatDialogRef<ProductDialog, Product>);
  protected readonly acts = signal<LegalAct[]>([]);
  protected readonly busy = signal(false);
  protected readonly model: ProductSave = {
    name: this.data.product?.name ?? '',
    legalActCode: this.data.product?.legalAct.code ?? '',
    standards: this.data.product?.standards ?? '',
    additionalLegislation: this.data.product?.additionalLegislation ?? '',
  };

  constructor() {
    this.api.legalActs().subscribe(a => this.acts.set(a));
  }

  protected selectedNotInForce(): boolean {
    return this.acts().some(a => a.code === this.model.legalActCode && !a.inForceToday);
  }

  protected submit(): void {
    this.busy.set(true);
    const body: ProductSave = { ...this.model, name: this.model.name.trim(),
      additionalLegislation: this.model.additionalLegislation?.trim() || null };
    const call = this.data.product
      ? this.api.updateProduct(this.data.product.id, body)
      : this.api.createProduct(this.data.manufacturerId, body);
    call.subscribe({ next: p => this.ref.close(p), error: () => this.busy.set(false) });
  }
}
