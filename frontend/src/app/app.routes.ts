import { Routes } from '@angular/router';
import { adminGuard, anonymousGuard, tenantGuard, termsGuard } from './core/auth';
import { Shell } from './shell/shell';

/** Route groups by role, each inside the shell; the login, terms and public QR pages are outside it. */
export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'login' },
  { path: 'login', canActivate: [anonymousGuard], loadComponent: () => import('./pages/login').then(m => m.LoginPage) },
  { path: 'terms', canActivate: [termsGuard], loadComponent: () => import('./pages/terms').then(m => m.TermsPage) },
  {
    // legacy address printed in the QR codes
    path: 'public-ui/users/:userId/machines/:machineId/serial-numbers/:snId',
    loadComponent: () => import('./pages/public/unit').then(m => m.PublicUnitPage),
  },
  {
    path: 'admin', component: Shell, canActivate: [adminGuard], children: [
      { path: '', pathMatch: 'full', redirectTo: 'clients' },
      { path: 'clients', loadComponent: () => import('./pages/admin/clients').then(m => m.ClientsPage) },
      { path: 'users/:id', loadComponent: () => import('./pages/admin/user').then(m => m.UserPage) },
      { path: 'manufacturers/:id', loadComponent: () => import('./pages/admin/manufacturer').then(m => m.ManufacturerPage) },
      { path: 'products/:id', loadComponent: () => import('./pages/admin/product').then(m => m.AdminProductPage) },
    ],
  },
  {
    path: 'app', component: Shell, canActivate: [tenantGuard], children: [
      { path: '', pathMatch: 'full', redirectTo: 'products' },
      { path: 'products', loadComponent: () => import('./pages/tenant/products').then(m => m.MyProductsPage) },
      { path: 'products/:id', loadComponent: () => import('./pages/tenant/product').then(m => m.MyProductPage) },
      { path: 'units/:id/declaration', loadComponent: () => import('./pages/tenant/declaration').then(m => m.DeclarationPage) },
    ],
  },
  { path: '**', loadComponent: () => import('./pages/not-found').then(m => m.NotFoundPage) },
];
