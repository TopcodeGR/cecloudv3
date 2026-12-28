import { Injectable, computed, inject, signal } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { Api } from './api';
import { I18n } from './i18n';
import { Me } from './models';

@Injectable({ providedIn: 'root' })
export class Auth {
  private readonly api = inject(Api);
  private readonly i18n = inject(I18n);
  private loaded: Promise<Me | null> | null = null;

  readonly me = signal<Me | null>(null);
  readonly isAdmin = computed(() => this.me()?.role === 'ADMIN');

  /** Loads the session once (also after a reload). */
  load(): Promise<Me | null> {
    this.loaded ??= firstValueFrom(this.api.me()).then(m => this.apply(m), () => this.apply(null));
    return this.loaded;
  }

  async login(username: string, password: string): Promise<Me> {
    // logout (and session expiry) removes the CSRF cookie: fetch a fresh one before the POST
    await firstValueFrom(this.api.me());
    const me = await firstValueFrom(this.api.login(username, password));
    this.loaded = Promise.resolve(this.apply(me));
    return me;
  }

  async logout(): Promise<void> {
    try { await firstValueFrom(this.api.logout()); } finally { this.clear(); }
  }

  /** Forget the session locally (after a 401). */
  clear(): void {
    this.me.set(null);
    this.loaded = Promise.resolve(null);
  }

  termsAccepted(): void {
    const m = this.me();
    if (m?.manufacturer) this.me.set({ ...m, manufacturer: { ...m.manufacturer, termsAccepted: true } });
  }

  home(me = this.me()): string {
    if (!me) return '/login';
    if (me.role === 'ADMIN') return '/admin/clients';
    return me.manufacturer && !me.manufacturer.termsAccepted ? '/terms' : '/app/products';
  }

  private apply(me: Me | null): Me | null {
    this.me.set(me);
    if (me?.manufacturer) this.i18n.setDefault(me.manufacturer.language);
    return me;
  }
}

export const anonymousGuard: CanActivateFn = async () => {
  const auth = inject(Auth);
  const me = await auth.load();
  return me ? inject(Router).parseUrl(auth.home(me)) : true;
};

export const adminGuard: CanActivateFn = async () => {
  const auth = inject(Auth);
  const me = await auth.load();
  if (me?.role === 'ADMIN') return true;
  return inject(Router).parseUrl(auth.home(me));
};

export const tenantGuard: CanActivateFn = async () => {
  const auth = inject(Auth);
  const me = await auth.load();
  if (me?.role === 'MANUFACTURER' && me.manufacturer?.termsAccepted) return true;
  return inject(Router).parseUrl(auth.home(me));
};

export const termsGuard: CanActivateFn = async () => {
  const auth = inject(Auth);
  const me = await auth.load();
  if (me?.role === 'MANUFACTURER' && me.manufacturer) return true;
  return inject(Router).parseUrl(auth.home(me));
};
