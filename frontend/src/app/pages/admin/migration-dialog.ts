import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButtonModule } from '@angular/material/button';
import { MatDialogModule } from '@angular/material/dialog';
import { MatIconModule } from '@angular/material/icon';
import { MatProgressBarModule } from '@angular/material/progress-bar';
import { MatRadioModule } from '@angular/material/radio';
import { EMPTY, Observable, Subject, catchError, exhaustMap, filter, interval, merge } from 'rxjs';
import { Api } from '../../core/api';
import { formatDateTime } from '../../core/format';
import { I18n, Key } from '../../core/i18n';
import { MigrationSource, MigrationStatus } from '../../core/models';
import { Dialogs } from '../../shared/dialogs';

const POLL_MS = 2000;
/** Entity names of the server's report → their label. */
const ENTITIES: Record<string, Key> = {
  manufacturer: 'migration.entity.manufacturer', login: 'migration.entity.login',
  'declaration defaults': 'migration.entity.defaults', product: 'migration.entity.product',
  unit: 'migration.entity.unit', declaration: 'migration.entity.declaration', document: 'migration.entity.document',
  file: 'migration.entity.file', logo: 'migration.entity.logo', signature: 'migration.entity.signature',
  'logo/signature': 'migration.entity.images',
};

/** Import of old data: choose the old application, check, import. The work runs on the server, the dialog follows it. */
@Component({
  selector: 'app-migration-dialog',
  imports: [MatButtonModule, MatDialogModule, MatIconModule, MatProgressBarModule, MatRadioModule],
  template: `
    <h2 mat-dialog-title>{{ i18n.t('migration.open') }}</h2>
    <mat-dialog-content>
      <p class="muted">{{ i18n.t('migration.intro') }}</p>
      @if (status(); as s) {
        <mat-radio-group class="sources" [attr.aria-label]="i18n.t('migration.source')" [value]="source()"
                         [disabled]="running()" (change)="chosen.set($event.value)">
          @for (o of s.sources; track o.source) {
            <mat-radio-button [value]="o.source" [disabled]="!o.available">
              {{ name(o.source) }}@if (!o.available) { <span class="muted small"> ({{ i18n.t('migration.notConfigured') }})</span> }
            </mat-radio-button>
          }
        </mat-radio-group>
      } @else { <mat-progress-bar mode="indeterminate" /> }

      @if (status()?.run; as r) {
        <div aria-live="polite">
          @if (r.state === 'RUNNING') {
            <p>{{ i18n.t(r.dryRun ? 'migration.checking' : 'migration.importing', name(r.source)) }}</p>
            <mat-progress-bar mode="indeterminate" />
          } @else {
            <div class="alert" [class.info]="r.state === 'DONE'" [class.bad]="r.state === 'FAILED'">
              <mat-icon>{{ r.state === 'DONE' ? 'check_circle' : 'error' }}</mat-icon>
              <span>{{ i18n.t(r.state === 'FAILED' ? 'migration.failed' : r.dryRun ? 'migration.checked' : 'migration.done',
                name(r.source), time(r.finishedAt)) }}</span>
            </div>
          }
        </div>
        @if (r.rows.length) {
          <div class="table-wrap">
            <table class="data">
              <thead><tr>
                <th>{{ i18n.t('migration.entity') }}</th><th class="num">{{ i18n.t('migration.added') }}</th>
                @if (has('updated')) { <th class="num">{{ i18n.t('migration.updated') }}</th> }
                @if (has('pending')) { <th class="num">{{ i18n.t('migration.pending') }}</th> }
                <th class="num">{{ i18n.t('migration.existing') }}</th><th class="num">{{ i18n.t('migration.leftOut') }}</th>
              </tr></thead>
              <tbody>
                @for (row of r.rows; track row.entity) {
                  <tr>
                    <td>{{ entity(row.entity) }}</td><td class="num"><strong>{{ row.added }}</strong></td>
                    @if (has('updated')) { <td class="num">{{ row.updated }}</td> }
                    @if (has('pending')) { <td class="num">{{ row.pending }}</td> }
                    <td class="num">{{ row.existing }}</td><td class="num">{{ row.leftOut }}</td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }
        @if (r.issues.length) {
          <details>
            <summary>{{ i18n.t('migration.issues', r.issues.length) }}</summary>
            <ul class="small" lang="en">
              @for (i of r.issues; track $index) { <li><span class="mono">{{ i.entity }} {{ i.legacyId }}</span>: {{ i.reason }}</li> }
            </ul>
          </details>
        }
      }
    </mat-dialog-content>
    <mat-dialog-actions align="end">
      <button mat-button mat-dialog-close>{{ i18n.t('common.close') }}</button>
      <button mat-stroked-button [disabled]="!ready()" (click)="start(true)">{{ i18n.t('migration.check') }}</button>
      <button mat-flat-button class="btn-gradient" [disabled]="!ready()" (click)="confirmImport()">{{ i18n.t('migration.import') }}</button>
    </mat-dialog-actions>`,
  styles: `
    .sources { display: grid; margin-bottom: 12px; }
    .alert mat-icon { flex: none; }
    details { margin-top: 16px; }
    summary { cursor: pointer; font-weight: 600; }
    ul { max-height: 220px; overflow: auto; padding-left: 20px; overflow-wrap: anywhere; }
  `,
})
export class MigrationDialog implements OnInit {
  protected readonly i18n = inject(I18n);
  private readonly api = inject(Api);
  private readonly dialogs = inject(Dialogs);
  private readonly load$ = new Subject<void>();

  protected readonly status = signal<MigrationStatus | null>(null);
  protected readonly chosen = signal<MigrationSource | null>(null);
  private readonly starting = signal(false);
  protected readonly running = computed(() => this.status()?.run?.state === 'RUNNING');
  /** The user's choice, else the source of the last run, else the first that is set up. */
  protected readonly source = computed<MigrationSource | null>(() => this.chosen() ?? this.status()?.run?.source
    ?? this.status()?.sources.find(s => s.available)?.source ?? null);
  protected readonly ready = computed(() => !this.starting() && !this.running()
    && !!this.status()?.sources.some(s => s.source === this.source() && s.available));

  constructor() {
    merge(this.load$, interval(POLL_MS).pipe(filter(() => this.running())))
      .pipe(exhaustMap(() => this.quiet(this.api.migration())), takeUntilDestroyed())
      .subscribe(s => this.status.set(s));
  }

  ngOnInit(): void { this.load$.next(); }

  protected name(source: MigrationSource): string { return this.i18n.t(`migration.source.${source}`); }

  protected entity(name: string): string { return ENTITIES[name] ? this.i18n.t(ENTITIES[name]) : name; }

  protected has(column: 'updated' | 'pending'): boolean { return !!this.status()?.run?.rows.some(r => r[column] > 0); }

  protected time(iso: string | null): string { return formatDateTime(iso, this.i18n.lang()); }

  protected async confirmImport(): Promise<void> {
    const ok = await this.dialogs.confirm({ title: this.i18n.t('migration.open'),
      message: this.i18n.t('migration.confirm', this.name(this.source()!)), action: this.i18n.t('migration.import') });
    if (ok) this.start(false);
  }

  protected start(dryRun: boolean): void {
    this.starting.set(true);
    this.api.startMigration(this.source()!, dryRun).subscribe({
      next: s => { this.status.set(s); this.starting.set(false); },
      // e.g. another administrator started one: show it
      error: () => { this.starting.set(false); this.load$.next(); },
    });
  }

  /** The interceptor shows the message; polling goes on. */
  private quiet<T>(o: Observable<T>): Observable<T> { return o.pipe(catchError(() => EMPTY)); }
}
