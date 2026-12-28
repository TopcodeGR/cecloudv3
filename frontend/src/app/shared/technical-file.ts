import { Component, computed, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { MatTooltipModule } from '@angular/material/tooltip';
import { Api } from '../core/api';
import { formatDateTime, formatSize } from '../core/format';
import { Notify } from '../core/http';
import { I18n } from '../core/i18n';
import { DocCategory, DocItem, TechnicalFile } from '../core/models';
import { Dialogs } from './dialogs';

interface Group { code: string; categories: { category: DocCategory; documents: DocItem[] }[]; }

/**
 * The technical file of a product, by category. Who may upload or delete in a category comes from the server
 * (rule file: the consultancy's categories vs the manufacturer's own). A category without files is listed only
 * for those who may upload to it: the administrator sees all of them.
 */
@Component({
  selector: 'app-technical-file',
  imports: [MatButtonModule, MatIconModule, MatTooltipModule],
  template: `
    <section class="card">
      <div class="card-header"><h2><mat-icon>folder_open</mat-icon>{{ i18n.t('files.title') }}</h2></div>
      @if (!file()) {
        <p class="muted">{{ i18n.t('common.loading') }}</p>
      }
      @for (group of groups(); track group.code) {
        <h3 class="group">{{ groupLabel(group.code) }}</h3>
        <div class="table-wrap">
          <table class="data">
            <tbody>
              @for (row of group.categories; track row.category.code) {
                <tr class="category">
                  <td colspan="3">
                    <div class="cat">
                      <span class="cat-name">{{ i18n.text(row.category.label) }}</span>
                      <span class="chip neutral">{{ row.category.uploadedBy === 'ADMIN' ? i18n.t('files.fromAdmin') : i18n.t('files.fromUser') }}</span>
                      @if (row.category.isPublic) { <span class="chip ok">{{ i18n.t('files.public') }}</span> }
                      @if (!row.category.current) { <span class="chip warn">{{ i18n.t('files.old') }}</span> }
                    </div>
                  </td>
                  <td class="icons">
                    @if (row.category.canUpload) {
                      <button mat-stroked-button (click)="picker.click()" [disabled]="busy() === row.category.code">
                        <mat-icon>upload</mat-icon>{{ i18n.t('common.upload') }}
                      </button>
                      <input #picker type="file" hidden (change)="upload(row.category, picker)" />
                    }
                  </td>
                </tr>
                @for (doc of row.documents; track doc.id) {
                  <tr>
                    <td class="file"><span class="file-name"><mat-icon class="muted">description</mat-icon>
                      <a [href]="api.documentUrl(scope(), doc.id)">{{ doc.filename }}</a></span></td>
                    <td class="muted small num nowrap">{{ size(doc.sizeBytes) }}</td>
                    <td class="muted small nowrap">{{ doc.uploadedAt ? when(doc.uploadedAt) : (doc.migrated ? i18n.t('common.migrated') : '') }}</td>
                    <td class="icons">
                      <a mat-icon-button [href]="api.documentUrl(scope(), doc.id)" [matTooltip]="i18n.t('common.download')"
                         [attr.aria-label]="i18n.t('common.download')"><mat-icon>download</mat-icon></a>
                      @if (doc.canDelete) {
                        <button mat-icon-button (click)="remove(doc)" [matTooltip]="i18n.t('common.delete')"
                                [attr.aria-label]="i18n.t('common.delete')"><mat-icon>delete</mat-icon></button>
                      }
                    </td>
                  </tr>
                }
              }
            </tbody>
          </table>
        </div>
      }
    </section>`,
  styles: `
    .group { font-size: 13px; text-transform: uppercase; letter-spacing: .05em; color: var(--app-muted); margin: 18px 0 4px; }
    tr.category td { background: var(--app-hover); }
    .cat { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
    .cat-name { font-weight: 600; }
    td.file { padding-left: 24px; width: 100%; word-break: break-word; }
    .file-name { display: flex; align-items: center; gap: 8px; }
    td.nowrap { white-space: nowrap; }
    td.file mat-icon { font-size: 18px; width: 18px; height: 18px; flex: none; }
  `,
})
export class TechnicalFileComponent {
  readonly scope = input.required<'admin' | 'tenant'>();
  readonly productId = input.required<number>();

  protected readonly api = inject(Api);
  protected readonly i18n = inject(I18n);
  private readonly notify = inject(Notify);
  private readonly dialogs = inject(Dialogs);
  protected readonly file = signal<TechnicalFile | null>(null);
  protected readonly busy = signal<string | null>(null);

  protected readonly groups = computed<Group[]>(() => {
    const f = this.file();
    if (!f) return [];
    const groups: Group[] = [];
    for (const c of f.categories) {
      const documents = f.documents.filter(d => d.categoryCode === c.code);
      if (!documents.length && !c.canUpload) continue;
      let g = groups.find(x => x.code === c.group);
      if (!g) groups.push(g = { code: c.group, categories: [] });
      g.categories.push({ category: c, documents });
    }
    return groups;
  });

  ngOnInit(): void { this.load(); }

  protected groupLabel(code: string): string {
    const key = `files.group.${code}` as Parameters<I18n['t']>[0];
    const s = this.i18n.t(key);
    return s === key ? code : s;
  }

  protected size(b: number): string { return formatSize(b, this.i18n.lang()); }
  protected when(iso: string): string { return formatDateTime(iso, this.i18n.lang()); }

  protected upload(category: DocCategory, picker: HTMLInputElement): void {
    const file = picker.files?.[0];
    picker.value = '';
    if (!file) return;
    this.busy.set(category.code);
    this.api.uploadDocument(this.scope(), this.productId(), category.code, file).subscribe({
      next: () => { this.busy.set(null); this.notify.ok(this.i18n.t('common.saved')); this.load(); },
      error: () => this.busy.set(null),
    });
  }

  protected async remove(doc: DocItem): Promise<void> {
    const ok = await this.dialogs.confirm({ title: this.i18n.t('common.confirmDelete'),
      message: this.i18n.t('files.deleteConfirm', doc.filename), action: this.i18n.t('common.delete'), danger: true });
    if (!ok) return;
    this.api.deleteDocument(this.scope(), doc.id).subscribe(() => {
      this.notify.ok(this.i18n.t('common.deleted'));
      this.load();
    });
  }

  private load(): void {
    this.api.technicalFile(this.scope(), this.productId()).subscribe(f => this.file.set(f));
  }
}
