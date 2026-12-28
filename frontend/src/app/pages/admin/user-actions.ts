import { Injectable, inject } from '@angular/core';
import { Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { Api } from '../../core/api';
import { Notify } from '../../core/http';
import { I18n } from '../../core/i18n';
import { Dialogs } from '../../shared/dialogs';

/** Password reset and deletion of a login, shared by the user page and the business page. */
@Injectable({ providedIn: 'root' })
export class UserActions {
  private readonly api = inject(Api);
  private readonly dialogs = inject(Dialogs);
  private readonly i18n = inject(I18n);
  private readonly notify = inject(Notify);
  private readonly router = inject(Router);

  async resetPassword(userId: number): Promise<boolean> {
    const v = await this.dialogs.prompt({ title: this.i18n.t('user.resetPassword'), action: this.i18n.t('common.save'), fields: [
      { name: 'password', label: this.i18n.t('user.newPassword'), type: 'password', hint: this.i18n.t('user.passwordHint'), maxLength: 200 },
    ] });
    if (!v) return false;
    await firstValueFrom(this.api.resetPassword(userId, v['password']!));
    this.notify.ok(this.i18n.t('user.passwordChanged'));
    return true;
  }

  /** Deletes the login and, through it, the business and everything under it (one transaction on the server). */
  async deleteUser(userId: number, name: string): Promise<void> {
    const ok = await this.dialogs.confirm({ title: this.i18n.t('user.delete'), message: this.i18n.t('user.deleteConfirm', name),
      action: this.i18n.t('common.delete'), danger: true });
    if (!ok) return;
    await firstValueFrom(this.api.deleteUser(userId));
    this.notify.ok(this.i18n.t('common.deleted'));
    await this.router.navigateByUrl('/admin/clients');
  }
}
