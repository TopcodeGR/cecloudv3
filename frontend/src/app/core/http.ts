import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { MatSnackBar } from '@angular/material/snack-bar';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { Auth } from './auth';
import { I18n } from './i18n';
import { Problem } from './models';

/** Short messages at the bottom of the screen. */
@Injectable({ providedIn: 'root' })
export class Notify {
  private readonly snack = inject(MatSnackBar);

  ok(message: string): void { this.snack.open(message, undefined, { duration: 3000 }); }
  error(message: string): void { this.snack.open(message, '×', { duration: 7000, politeness: 'assertive' }); }
}

/** Server messages are localised by the server from this header. */
export const languageInterceptor: HttpInterceptorFn = (req, next) =>
  next(req.clone({ setHeaders: { 'Accept-Language': inject(I18n).lang() } }));

/** The message to show for a failed call: the server's ProblemDetail text, else a generic one. */
export function problemMessage(err: unknown, i18n: I18n): string {
  if (err instanceof HttpErrorResponse) {
    if (err.status === 0) return i18n.t('error.network');
    const p = err.error as Problem | null;
    if (p && typeof p === 'object') {
      if (p.fields && Object.keys(p.fields).length) return Object.values(p.fields).join(' · ');
      if (p.detail) return p.detail;
    }
  }
  return i18n.t('error.unexpected');
}

/**
 * 401 → back to the login page; 412 (terms not accepted) → the terms page; every other error is shown as a
 * message unless the request asked to handle errors itself (`X-Silent` header).
 */
export const errorInterceptor: HttpInterceptorFn = (req, next) => {
  const router = inject(Router);
  const auth = inject(Auth);
  const notify = inject(Notify);
  const i18n = inject(I18n);
  const silent = req.headers.has('X-Silent');
  const request = silent ? req.clone({ headers: req.headers.delete('X-Silent') }) : req;
  return next(request).pipe(catchError((err: unknown) => {
    if (err instanceof HttpErrorResponse) {
      const isAuthCall = req.url.startsWith('/api/auth/');
      const isPublic = req.url.startsWith('/api/public/');
      if (err.status === 401 && !isAuthCall && !isPublic) {
        if (auth.me()) notify.error(i18n.t('error.session'));
        auth.clear();
        void router.navigateByUrl('/login');
        return throwError(() => err);
      }
      if (err.status === 412) {
        void router.navigateByUrl('/terms');
        return throwError(() => err);
      }
    }
    if (!silent) notify.error(problemMessage(err, i18n));
    return throwError(() => err);
  }));
};
