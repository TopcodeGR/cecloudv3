import { Component, inject } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { Router } from '@angular/router';
import { Observable } from 'rxjs';
import { Api } from '../../core/api';
import { I18n } from '../../core/i18n';
import { ClientRow, Page } from '../../core/models';
import { Dialogs } from '../../shared/dialogs';
import { ListPage } from '../../shared/list-page';
import { MigrationDialog } from './migration-dialog';

/** The administrator's client list (legacy "Χρήστες"): logins and their business details. */
@Component({
  selector: 'app-clients',
  imports: [MatButtonModule, MatFormFieldModule, MatIconModule, MatInputModule, MatPaginatorModule, MatProgressBarModule],
  template: `
    <div class="page">
      <div class="page-header">
        <h1>{{ i18n.t('clients.title') }}</h1>
        <div class="actions">
          <button mat-stroked-button (click)="migrate()"><mat-icon>move_to_inbox</mat-icon>{{ i18n.t('migration.open') }}</button>
          <button mat-flat-button class="btn-gradient" (click)="create()"><mat-icon>person_add</mat-icon>{{ i18n.t('clients.new') }}</button>
        </div>
      </div>
      <section class="card">
        <div class="filters">
          <mat-form-field appearance="outline" subscriptSizing="dynamic">
            <mat-icon matPrefix>search</mat-icon>
            <mat-label>{{ i18n.t('common.search') }}</mat-label>
            <input matInput [placeholder]="i18n.t('clients.search')" (input)="search($any($event.target).value)" />
          </mat-form-field>
        </div>
        @if (loading()) { <mat-progress-bar mode="indeterminate" /> }
        <div class="table-wrap">
          <table class="data">
            <thead><tr>
              <th>{{ i18n.t('clients.username') }}</th><th>{{ i18n.t('clients.business') }}</th>
              <th>{{ i18n.t('clients.vat') }}</th><th class="num">{{ i18n.t('clients.products') }}</th>
              <th>{{ i18n.t('clients.terms') }}</th>
            </tr></thead>
            <tbody>
              @for (c of items(); track (c.userId ?? 'm' + c.manufacturerId)) {
                <tr class="link" tabindex="0" (click)="open(c)" (keydown.enter)="open(c)">
                  <td>
                    @if (c.username) { <strong>{{ c.username }}</strong> } @else { <span class="muted">{{ i18n.t('clients.noLogin') }}</span> }
                    @if (c.locked) { <span class="chip bad">{{ i18n.t('clients.locked') }}</span> }
                  </td>
                  <td>@if (c.businessName) { {{ c.businessName }} } @else { <span class="muted">{{ i18n.t('clients.noProfile') }}</span> }</td>
                  <td class="mono">{{ c.vatNumber }}</td>
                  <td class="num">{{ c.manufacturerId ? c.productCount : '' }}</td>
                  <td>
                    @if (c.termsAccepted === true) { <span class="chip ok">{{ i18n.t('clients.termsAccepted') }}</span> }
                    @if (c.termsAccepted === false) { <span class="chip warn">{{ i18n.t('clients.termsPending') }}</span> }
                  </td>
                </tr>
              } @empty {
                @if (!loading()) { <tr><td colspan="5" class="empty">{{ i18n.t('clients.empty') }}</td></tr> }
              }
            </tbody>
          </table>
        </div>
        <mat-paginator [length]="total()" [pageIndex]="page()" [pageSize]="size()" [pageSizeOptions]="[20, 50, 100]"
                       (page)="onPage($event)" />
      </section>
    </div>`,
  styles: `.chip { margin-left: 8px; }`,
})
export class ClientsPage extends ListPage<ClientRow> {
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  private readonly dialogs = inject(Dialogs);
  private readonly dialog = inject(MatDialog);

  protected fetch(q: string, page: number, size: number): Observable<Page<ClientRow>> {
    return this.api.clients(q, page, size);
  }

  protected open(c: ClientRow): void {
    void this.router.navigate(c.manufacturerId ? ['/admin/manufacturers', c.manufacturerId] : ['/admin/users', c.userId]);
  }

  /** The list may have new clients afterwards. */
  protected migrate(): void {
    this.dialog.open(MigrationDialog, { width: '760px', maxWidth: '94vw' }).afterClosed().subscribe(() => this.reload());
  }

  /** Legacy order: the login first, then its business details. */
  protected async create(): Promise<void> {
    const v = await this.dialogs.prompt({ title: this.i18n.t('clients.new'), action: this.i18n.t('common.add'), fields: [
      { name: 'username', label: this.i18n.t('clients.username'), type: 'text', maxLength: 250 },
      { name: 'password', label: this.i18n.t('user.password'), type: 'password', hint: this.i18n.t('user.passwordHint'), maxLength: 200 },
    ] });
    if (!v) return;
    this.api.createUser(v['username']!.trim(), v['password']!).subscribe(u => void this.router.navigate(['/admin/users', u.id]));
  }
}
