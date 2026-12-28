import { Component, Injectable, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { firstValueFrom } from 'rxjs';
import { I18n } from '../core/i18n';

export interface ConfirmData { title: string; message: string; action: string; danger?: boolean; }

@Component({
  selector: 'app-confirm-dialog',
  imports: [MatDialogModule, MatButtonModule],
  template: `
    <h2 mat-dialog-title>{{ data.title }}</h2>
    <mat-dialog-content><p class="message">{{ data.message }}</p></mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close>{{ i18n.t('common.cancel') }}</button>
      <button mat-flat-button [class.danger]="data.danger" [mat-dialog-close]="true" cdkFocusInitial>{{ data.action }}</button>
    </mat-dialog-actions>`,
  styles: `.message { white-space: pre-line; max-width: 480px; }
    .danger { --mat-button-filled-container-color: var(--bad-fg); --mat-button-filled-label-text-color: var(--app-card); }`,
})
export class ConfirmDialog {
  protected readonly data = inject<ConfirmData>(MAT_DIALOG_DATA);
  protected readonly i18n = inject(I18n);
}

/** One input field (password, quantity…): returns the value or null when cancelled. */
export interface PromptField { name: string; label: string; type: 'text' | 'password' | 'number'; value?: string;
  hint?: string; required?: boolean; min?: number; max?: number; maxLength?: number; }
export interface PromptData { title: string; action: string; fields: PromptField[]; }

@Component({
  selector: 'app-prompt-dialog',
  imports: [MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, FormsModule],
  template: `
    <form #f="ngForm" (ngSubmit)="f.valid && submit()">
      <h2 mat-dialog-title>{{ data.title }}</h2>
      <mat-dialog-content class="fields">
        @for (field of data.fields; track field.name) {
          <mat-form-field appearance="outline">
            <mat-label>{{ field.label }}</mat-label>
            <input matInput [name]="field.name" [type]="field.type" [(ngModel)]="values()[field.name]"
                   [required]="field.required ?? true" [min]="field.min ?? null" [max]="field.max ?? null"
                   [attr.maxlength]="field.maxLength ?? null" [attr.autocomplete]="field.type === 'password' ? 'new-password' : 'off'" />
            @if (field.hint) { <mat-hint>{{ field.hint }}</mat-hint> }
          </mat-form-field>
        }
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>{{ i18n.t('common.cancel') }}</button>
        <button mat-flat-button class="btn-gradient" type="submit" [disabled]="f.invalid">{{ data.action }}</button>
      </mat-dialog-actions>
    </form>`,
  styles: `.fields { display: grid; gap: 8px; min-width: min(420px, 80vw); padding-top: 8px !important; }`,
})
export class PromptDialog {
  protected readonly data = inject<PromptData>(MAT_DIALOG_DATA);
  protected readonly i18n = inject(I18n);
  private readonly ref = inject(MatDialogRef<PromptDialog, Record<string, string>>);
  protected readonly values = signal<Record<string, string>>(
    Object.fromEntries(this.data.fields.map(f => [f.name, f.value ?? ''])));

  submit(): void { this.ref.close({ ...this.values() }); }
}

@Injectable({ providedIn: 'root' })
export class Dialogs {
  private readonly dialog = inject(MatDialog);

  confirm(data: ConfirmData): Promise<boolean> {
    return firstValueFrom(this.dialog.open(ConfirmDialog, { data, autoFocus: 'dialog' }).afterClosed())
      .then(r => r === true);
  }

  prompt(data: PromptData): Promise<Record<string, string> | null> {
    return firstValueFrom(this.dialog.open(PromptDialog, { data }).afterClosed()).then(r => r ?? null);
  }
}
