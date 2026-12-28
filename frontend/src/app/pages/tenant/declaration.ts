import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { RouterLink } from '@angular/router';
import { Api } from '../../core/api';
import { formatDate } from '../../core/format';
import { Notify } from '../../core/http';
import { I18n } from '../../core/i18n';
import { Declaration, DeclarationSave } from '../../core/models';

/**
 * The declaration of one unit. The template fields are generated from the declaration-template version that
 * the server chose for the issue date (rule files), never written per legal act here.
 */
@Component({
  selector: 'app-declaration',
  imports: [FormsModule, MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, RouterLink],
  template: `
    @if (d(); as d) {
      <div class="page narrow">
        <div class="page-header">
          <div>
            <div class="crumbs"><a routerLink="/app/products">{{ i18n.t('products.mine') }}</a> /
              <a [routerLink]="['/app/products', d.productId]">{{ d.productName }}</a> /</div>
            <h1>{{ i18n.text(d.template.title) }}</h1>
            <div class="sub muted small">
              {{ d.typeDesignation }} · <span class="mono">{{ d.serialNumber }}</span>
              @if (d.migrated) { <span class="chip neutral">{{ i18n.t('common.migrated') }}</span> }
            </div>
          </div>
          <a mat-stroked-button [href]="api.declarationPdfUrl(d.unitId)"><mat-icon>picture_as_pdf</mat-icon>{{ i18n.t('declaration.pdf') }}</a>
        </div>
        <form #f="ngForm" (ngSubmit)="f.valid && save()">
          <section class="card accent">
            <p class="muted small template">{{ templateLine(d) }}</p>
            <div class="form-grid">
              <mat-form-field appearance="outline">
                <mat-label>{{ i18n.t('declaration.issueDate') }}</mat-label>
                <input matInput type="date" name="issueDate" [(ngModel)]="model.issueDate" required />
              </mat-form-field>
              <mat-form-field appearance="outline">
                <mat-label>{{ i18n.t('declaration.productionDate') }}</mat-label>
                <input matInput type="date" name="productionDate" [(ngModel)]="model.productionDate" required />
              </mat-form-field>
              <mat-form-field appearance="outline">
                <mat-label>{{ i18n.t('declaration.signatory') }}</mat-label>
                <input matInput name="signatoryName" [(ngModel)]="model.signatoryName" maxlength="255" />
              </mat-form-field>
              <mat-form-field appearance="outline">
                <mat-label>{{ i18n.t('declaration.signaturePlace') }}</mat-label>
                <input matInput name="signaturePlace" [(ngModel)]="model.signaturePlace" maxlength="255" />
              </mat-form-field>
            </div>
            @for (field of d.template.fields; track field.code) {
              <mat-form-field appearance="outline">
                <mat-label>{{ i18n.text(field.label) }}</mat-label>
                @if (field.type === 'LONG_TEXT') {
                  <textarea matInput [name]="field.code" [(ngModel)]="model.fields[field.code]" rows="3"
                            [required]="field.required" [attr.maxlength]="field.maxLength"></textarea>
                } @else {
                  <input matInput [name]="field.code" [(ngModel)]="model.fields[field.code]"
                         [required]="field.required" [attr.maxlength]="field.maxLength" />
                }
                @if (field.maxLength) { <mat-hint align="end">{{ (model.fields[field.code] ?? '').length }} / {{ field.maxLength }}</mat-hint> }
              </mat-form-field>
            }
            <mat-form-field appearance="outline">
              <mat-label>{{ i18n.t('declaration.beneficiary') }}</mat-label>
              <input matInput name="beneficiaryName" [(ngModel)]="model.beneficiaryName" maxlength="1000" />
              <mat-hint>{{ i18n.t('declaration.beneficiaryHint') }}</mat-hint>
            </mat-form-field>
            <div class="actions">
              <button mat-flat-button class="btn-gradient" type="submit" [disabled]="f.invalid || busy()">{{ i18n.t('common.save') }}</button>
            </div>
          </section>
        </form>
      </div>
    }`,
  styles: `.narrow { max-width: 960px; } .sub { display: flex; gap: 8px; align-items: center; margin-top: 6px; }
    .template { margin-top: 0; }`,
})
export class DeclarationPage {
  readonly id = input.required<string>();
  protected readonly i18n = inject(I18n);
  protected readonly api = inject(Api);
  private readonly notify = inject(Notify);
  protected readonly d = signal<Declaration | null>(null);
  protected readonly busy = signal(false);
  protected model: DeclarationSave = emptyModel();
  private readonly unitId = computed(() => Number(this.id()));

  constructor() {
    effect(() => this.api.declaration(this.unitId()).subscribe(d => this.show(d)));
  }

  protected templateLine(d: Declaration): string {
    const t = d.template;
    return this.i18n.t('declaration.template', t.legalActName, t.version, formatDate(t.validFrom))
      + (t.validTo ? this.i18n.t('declaration.templateUntil', formatDate(t.validTo)) : '') + ')';
  }

  protected save(): void {
    this.busy.set(true);
    const fields = Object.fromEntries(Object.entries(this.model.fields).filter(([, v]) => v?.trim()));
    this.api.saveDeclaration(this.unitId(), { ...this.model, fields, beneficiaryName: this.model.beneficiaryName?.trim() || null })
      .subscribe({
        next: d => { this.show(d); this.busy.set(false); this.notify.ok(this.i18n.t('declaration.saved')); },
        error: () => this.busy.set(false),
      });
  }

  private show(d: Declaration): void {
    this.d.set(d);
    this.model = { issueDate: d.issueDate, productionDate: d.productionDate, signatoryName: d.signatoryName,
      signaturePlace: d.signaturePlace, beneficiaryName: d.beneficiaryName, fields: { ...d.fields } };
  }
}

function emptyModel(): DeclarationSave {
  return { issueDate: '', productionDate: '', signatoryName: '', signaturePlace: '', beneficiaryName: null, fields: {} };
}
