import { Component, inject } from '@angular/core';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIconModule } from '@angular/material/icon';
import { MatInputModule } from '@angular/material/input';
import { MatPaginatorModule } from '@angular/material/paginator';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { Api } from '../../core/api';
import { I18n } from '../../core/i18n';
import { Page, ProductListItem } from '../../core/models';
import { ListPage } from '../../shared/list-page';

/** Legacy "Τα μηχανήματά/ προϊόντα μου". */
@Component({
  selector: 'app-my-products',
  imports: [MatFormFieldModule, MatIconModule, MatInputModule, MatPaginatorModule, MatProgressBarModule, RouterLink],
  template: `
    <div class="page">
      <div class="page-header"><h1>{{ i18n.t('products.mine') }}</h1></div>
      <section class="card">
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
                <tr class="link" tabindex="0" [routerLink]="['/app/products', p.id]">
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
      </section>
    </div>`,
})
export class MyProductsPage extends ListPage<ProductListItem> {
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);

  protected fetch(q: string, page: number, size: number): Observable<Page<ProductListItem>> {
    return this.api.myProducts(q, page, size);
  }
}
