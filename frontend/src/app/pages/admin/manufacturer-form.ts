import { Component, effect, inject, input, output, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { I18n, Key } from '../../core/i18n';
import { ManufacturerSave } from '../../core/models';

const EMPTY: ManufacturerSave = { businessName: '', vatNumber: '', taxOffice: '', country: 'GR', city: '',
  postalCode: '', street: '', streetNumber: '', phone: '', language: 'el' };

/** Business details (legacy "Δεδομένα χρήστη"). */
@Component({
  selector: 'app-manufacturer-form',
  imports: [FormsModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule],
  template: `
    <form #f="ngForm" (ngSubmit)="f.valid && save.emit(model())">
      <div class="form-grid">
        @for (field of fields; track field.name) {
          <mat-form-field appearance="outline" [class.wide]="field.name === 'businessName'">
            <mat-label>{{ i18n.t(field.label) }}</mat-label>
            <input matInput [name]="field.name" [(ngModel)]="model()[field.name]" maxlength="255"
                   [required]="field.name === 'businessName'" />
          </mat-form-field>
        }
        <mat-form-field appearance="outline">
          <mat-label>{{ i18n.t('manufacturer.language') }}</mat-label>
          <mat-select name="language" [(ngModel)]="model().language" required>
            <mat-option value="el">Ελληνικά</mat-option>
            <mat-option value="en">English</mat-option>
          </mat-select>
        </mat-form-field>
      </div>
      <div class="actions">
        <button mat-flat-button class="btn-gradient" type="submit" [disabled]="f.invalid || busy()">{{ action() }}</button>
      </div>
    </form>`,
})
export class ManufacturerForm {
  readonly value = input<ManufacturerSave | null>(null);
  readonly action = input.required<string>();
  readonly busy = input(false);
  readonly save = output<ManufacturerSave>();
  protected readonly i18n = inject(I18n);
  protected readonly model = signal<ManufacturerSave>({ ...EMPTY });

  protected readonly fields: { name: Exclude<keyof ManufacturerSave, 'language'>; label: Key }[] = [
    { name: 'businessName', label: 'manufacturer.businessName' },
    { name: 'vatNumber', label: 'manufacturer.vatNumber' },
    { name: 'taxOffice', label: 'manufacturer.taxOffice' },
    { name: 'street', label: 'manufacturer.street' },
    { name: 'streetNumber', label: 'manufacturer.streetNumber' },
    { name: 'postalCode', label: 'manufacturer.postalCode' },
    { name: 'city', label: 'manufacturer.city' },
    { name: 'country', label: 'manufacturer.country' },
    { name: 'phone', label: 'manufacturer.phone' },
  ];

  constructor() {
    effect(() => {
      const v = this.value();
      this.model.set(v ? pick(v) : { ...EMPTY });
    });
  }
}

function pick(v: ManufacturerSave): ManufacturerSave {
  return { businessName: v.businessName, vatNumber: v.vatNumber, taxOffice: v.taxOffice, country: v.country,
    city: v.city, postalCode: v.postalCode, street: v.street, streetNumber: v.streetNumber, phone: v.phone,
    language: v.language };
}
