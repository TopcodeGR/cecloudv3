import { Directive, Injectable, OnInit, inject, signal } from '@angular/core';
import { MatPaginatorIntl, PageEvent } from '@angular/material/paginator';
import { Observable, Subject, debounceTime } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { I18n } from '../core/i18n';
import { Page } from '../core/models';

/** Paged, searchable list: subclasses only say how to fetch a page. */
@Directive()
export abstract class ListPage<T> implements OnInit {
  readonly items = signal<T[]>([]);
  readonly total = signal(0);
  readonly page = signal(0);
  readonly size = signal(20);
  readonly q = signal('');
  readonly loading = signal(true);
  private readonly search$ = new Subject<string>();

  protected abstract fetch(q: string, page: number, size: number): Observable<Page<T>>;

  constructor() {
    this.search$.pipe(debounceTime(300), takeUntilDestroyed()).subscribe(q => {
      this.q.set(q);
      this.page.set(0);
      this.reload();
    });
  }

  ngOnInit(): void { this.reload(); }

  search(q: string): void { this.search$.next(q.trim()); }

  onPage(e: PageEvent): void {
    this.page.set(e.pageIndex);
    this.size.set(e.pageSize);
    this.reload();
  }

  reload(): void {
    this.loading.set(true);
    this.fetch(this.q(), this.page(), this.size()).subscribe({
      next: p => { this.items.set(p.items); this.total.set(p.total); this.loading.set(false); },
      error: () => this.loading.set(false),
    });
  }
}

/** Paginator texts in the UI language. */
@Injectable()
export class LocalizedPaginator extends MatPaginatorIntl {
  private readonly i18n = inject(I18n);
  override itemsPerPageLabel = '';
  override getRangeLabel = (page: number, size: number, length: number): string => {
    if (length === 0) return `0 ${this.i18n.t('common.of')} 0`;
    const start = page * size;
    return `${start + 1} – ${Math.min(start + size, length)} ${this.i18n.t('common.of')} ${length}`;
  };

  refresh(): void {
    this.itemsPerPageLabel = this.i18n.t('common.rowsPerPage');
    this.changes.next();
  }
}
