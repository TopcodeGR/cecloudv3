import { Component, effect, inject, input, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatIconModule } from '@angular/material/icon';
import { Router, RouterLink } from '@angular/router';
import { Api } from '../../core/api';
import { I18n } from '../../core/i18n';
import { ManufacturerSave, UserView } from '../../core/models';
import { ManufacturerForm } from './manufacturer-form';
import { UserActions } from './user-actions';

/** A login without business details (new, or such legacy rows): create the details, reset, delete. */
@Component({
  selector: 'app-user',
  imports: [MatButtonModule, MatIconModule, RouterLink, ManufacturerForm],
  template: `
    <div class="page">
      <div class="page-header">
        <div>
          <div class="crumbs"><a routerLink="/admin/clients">{{ i18n.t('clients.title') }}</a> /</div>
          <h1>{{ user()?.username }}</h1>
        </div>
        @if (user(); as u) {
          <div class="actions">
            <button mat-stroked-button (click)="actions.resetPassword(u.id).then(reload)"><mat-icon>key</mat-icon>{{ i18n.t('user.resetPassword') }}</button>
            @if (u.role === 'MANUFACTURER') {
              <button mat-stroked-button (click)="actions.deleteUser(u.id, u.username)"><mat-icon>delete</mat-icon>{{ i18n.t('user.delete') }}</button>
            }
          </div>
        }
      </div>
      @if (user()?.locked) { <div class="alert bad"><span class="material-symbols-outlined">lock</span>{{ i18n.t('user.locked') }}</div> }
      @if (user()?.role === 'MANUFACTURER') {
        <section class="card accent">
          <h2><mat-icon>storefront</mat-icon>{{ i18n.t('user.createProfile') }}</h2>
          <app-manufacturer-form [action]="i18n.t('user.createProfile')" [busy]="busy()" (save)="createProfile($event)" />
        </section>
      }
    </div>`,
})
export class UserPage {
  readonly id = input.required<string>();
  protected readonly i18n = inject(I18n);
  protected readonly actions = inject(UserActions);
  private readonly api = inject(Api);
  private readonly router = inject(Router);
  protected readonly user = signal<UserView | null>(null);
  protected readonly busy = signal(false);

  constructor() {
    effect(() => this.load(Number(this.id())));
  }

  protected readonly reload = () => this.load(Number(this.id()));

  private load(id: number): void {
    this.api.user(id).subscribe(u => {
      if (u.manufacturerId) void this.router.navigate(['/admin/manufacturers', u.manufacturerId], { replaceUrl: true });
      else this.user.set(u);
    });
  }

  protected createProfile(body: ManufacturerSave): void {
    this.busy.set(true);
    this.api.createManufacturer(Number(this.id()), body).subscribe({
      next: m => void this.router.navigate(['/admin/manufacturers', m.id], { replaceUrl: true }),
      error: () => this.busy.set(false),
    });
  }
}
