import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  ClientRow, Declaration, DeclarationDefaults, DeclarationSave, DocItem, FieldDef, LegalAct, Manufacturer,
  ManufacturerSave, Me, MigrationSource, MigrationStatus, Page, Product, ProductListItem, ProductSave, PublicUnit, TechnicalFile, Terms, Unit, UserView,
} from './models';

/** Every HTTP call of the app. Downloads are plain links (same origin, session cookie), see the `*Url` helpers. */
@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);

  // ------------------------------------------------------------------ auth, terms, reference
  me(): Observable<Me | null> { return this.http.get<Me | null>('/api/auth/me'); }
  login(username: string, password: string): Observable<Me> {
    return this.http.post<Me>('/api/auth/login', { username, password });
  }
  logout(): Observable<void> { return this.http.post<void>('/api/auth/logout', null); }
  terms(): Observable<Terms> { return this.http.get<Terms>('/api/terms'); }
  acceptTerms(): Observable<void> { return this.http.post<void>('/api/terms/accept', null); }
  legalActs(): Observable<LegalAct[]> { return this.http.get<LegalAct[]>('/api/legal-acts'); }

  // ------------------------------------------------------------------ administrator: clients
  clients(q: string, page: number, size: number): Observable<Page<ClientRow>> {
    return this.http.get<Page<ClientRow>>('/api/admin/clients', { params: params({ q, page, size }) });
  }
  user(id: number): Observable<UserView> { return this.http.get<UserView>(`/api/admin/users/${id}`); }
  createUser(username: string, password: string): Observable<{ id: number; username: string }> {
    return this.http.post<{ id: number; username: string }>('/api/admin/users', { username, password });
  }
  resetPassword(userId: number, password: string): Observable<void> {
    return this.http.put<void>(`/api/admin/users/${userId}/password`, { password });
  }
  deleteUser(userId: number): Observable<void> { return this.http.delete<void>(`/api/admin/users/${userId}`); }
  createManufacturer(userId: number, body: ManufacturerSave): Observable<Manufacturer> {
    return this.http.post<Manufacturer>(`/api/admin/users/${userId}/manufacturer`, body);
  }
  manufacturer(id: number): Observable<Manufacturer> { return this.http.get<Manufacturer>(`/api/admin/manufacturers/${id}`); }
  updateManufacturer(id: number, body: ManufacturerSave): Observable<Manufacturer> {
    return this.http.put<Manufacturer>(`/api/admin/manufacturers/${id}`, body);
  }
  deleteManufacturer(id: number): Observable<void> { return this.http.delete<void>(`/api/admin/manufacturers/${id}`); }
  uploadImage(id: number, kind: 'logo' | 'signature', file: File): Observable<void> {
    return this.http.put<void>(`/api/admin/manufacturers/${id}/${kind}`, form(file));
  }
  deleteImage(id: number, kind: 'logo' | 'signature'): Observable<void> {
    return this.http.delete<void>(`/api/admin/manufacturers/${id}/${kind}`);
  }
  imageUrl(id: number, kind: 'logo' | 'signature', version = 0): string {
    return `/api/admin/manufacturers/${id}/${kind}?v=${version}`;
  }
  declarationFields(): Observable<FieldDef[]> { return this.http.get<FieldDef[]>('/api/admin/declaration-fields'); }
  defaults(id: number): Observable<DeclarationDefaults> {
    return this.http.get<DeclarationDefaults>(`/api/admin/manufacturers/${id}/declaration-defaults`);
  }
  saveDefaults(id: number, body: DeclarationDefaults): Observable<DeclarationDefaults> {
    return this.http.put<DeclarationDefaults>(`/api/admin/manufacturers/${id}/declaration-defaults`, body);
  }

  // ------------------------------------------------------------------ administrator: import of old data
  migration(): Observable<MigrationStatus> { return this.http.get<MigrationStatus>('/api/admin/migration'); }
  startMigration(source: MigrationSource, dryRun: boolean): Observable<MigrationStatus> {
    return this.http.post<MigrationStatus>('/api/admin/migration', { source, dryRun });
  }

  // ------------------------------------------------------------------ products (admin and tenant)
  adminProducts(manufacturerId: number, q: string, page: number, size: number): Observable<Page<ProductListItem>> {
    return this.http.get<Page<ProductListItem>>(`/api/admin/manufacturers/${manufacturerId}/products`,
      { params: params({ q, page, size }) });
  }
  createProduct(manufacturerId: number, body: ProductSave): Observable<Product> {
    return this.http.post<Product>(`/api/admin/manufacturers/${manufacturerId}/products`, body);
  }
  adminProduct(id: number): Observable<Product> { return this.http.get<Product>(`/api/admin/products/${id}`); }
  updateProduct(id: number, body: ProductSave): Observable<Product> {
    return this.http.put<Product>(`/api/admin/products/${id}`, body);
  }
  deleteProduct(id: number): Observable<void> { return this.http.delete<void>(`/api/admin/products/${id}`); }
  myProducts(q: string, page: number, size: number): Observable<Page<ProductListItem>> {
    return this.http.get<Page<ProductListItem>>('/api/products', { params: params({ q, page, size }) });
  }
  myProduct(id: number): Observable<Product> { return this.http.get<Product>(`/api/products/${id}`); }

  // ------------------------------------------------------------------ units
  adminUnits(productId: number): Observable<Unit[]> { return this.http.get<Unit[]>(`/api/admin/products/${productId}/units`); }
  reserveUnits(productId: number, count: number): Observable<Unit[]> {
    return this.http.post<Unit[]>(`/api/admin/products/${productId}/units/batch`, { count });
  }
  deleteUnit(id: number): Observable<void> { return this.http.delete<void>(`/api/admin/units/${id}`); }
  qrUrl(unitId: number): string { return `/api/admin/units/${unitId}/qr.png`; }
  adminDeclarationPdfUrl(unitId: number): string { return `/api/admin/units/${unitId}/declaration.pdf`; }
  myUnits(productId: number): Observable<Unit[]> { return this.http.get<Unit[]>(`/api/products/${productId}/units`); }
  updateUnit(id: number, serialNumber: string, typeDesignation: string | null): Observable<Unit> {
    return this.http.put<Unit>(`/api/units/${id}`, { serialNumber, typeDesignation });
  }

  // ------------------------------------------------------------------ declarations (tenant)
  declaration(unitId: number): Observable<Declaration> { return this.http.get<Declaration>(`/api/units/${unitId}/declaration`); }
  createDeclaration(unitId: number): Observable<Declaration> {
    return this.http.post<Declaration>(`/api/units/${unitId}/declaration`, null);
  }
  saveDeclaration(unitId: number, body: DeclarationSave): Observable<Declaration> {
    return this.http.put<Declaration>(`/api/units/${unitId}/declaration`, body);
  }
  declarationPdfUrl(unitId: number): string { return `/api/units/${unitId}/declaration.pdf`; }

  // ------------------------------------------------------------------ technical file
  technicalFile(scope: 'admin' | 'tenant', productId: number): Observable<TechnicalFile> {
    return this.http.get<TechnicalFile>(`${base(scope)}/products/${productId}/documents`);
  }
  uploadDocument(scope: 'admin' | 'tenant', productId: number, category: string, file: File): Observable<DocItem> {
    return this.http.post<DocItem>(`${base(scope)}/products/${productId}/documents`, form(file),
      { params: params({ category }) });
  }
  deleteDocument(scope: 'admin' | 'tenant', id: number): Observable<void> {
    return this.http.delete<void>(`${base(scope)}/documents/${id}`);
  }
  documentUrl(scope: 'admin' | 'tenant', id: number): string { return `${base(scope)}/documents/${id}/content`; }

  // ------------------------------------------------------------------ public unit page (QR code)
  publicUnit(publicId: string, productId: number, unitId: number): Observable<PublicUnit> {
    // the page shows its own "not found" message
    return this.http.get<PublicUnit>(`/api/public/units/${publicId}/${productId}/${unitId}`, { headers: { 'X-Silent': '1' } });
  }
  publicDeclarationUrl(publicId: string, productId: number, unitId: number): string {
    return `/api/public/units/${publicId}/${productId}/${unitId}/declaration.pdf`;
  }
  publicDocumentUrl(publicId: string, productId: number, unitId: number, documentId: number): string {
    return `/api/public/units/${publicId}/${productId}/${unitId}/documents/${documentId}`;
  }
}

function base(scope: 'admin' | 'tenant'): string { return scope === 'admin' ? '/api/admin' : '/api'; }

function form(file: File): FormData {
  const f = new FormData();
  f.append('file', file, file.name);
  return f;
}

function params(values: Record<string, string | number | null | undefined>): HttpParams {
  let p = new HttpParams();
  for (const [k, v] of Object.entries(values)) {
    if (v !== null && v !== undefined && v !== '') p = p.set(k, String(v));
  }
  return p;
}
