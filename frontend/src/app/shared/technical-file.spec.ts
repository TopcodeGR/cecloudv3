import { TestBed } from '@angular/core/testing';
import { of } from 'rxjs';
import { describe, expect, it } from 'vitest';
import { Api } from '../core/api';
import { DocCategory, TechnicalFile } from '../core/models';
import { TechnicalFileComponent } from './technical-file';

const category = (code: string, group: string, uploadedBy: 'ADMIN' | 'MANUFACTURER', canUpload: boolean): DocCategory =>
  ({ code, label: { el: code, en: code }, group, uploadedBy, isPublic: false, canUpload, current: true });

/** One file, in DESIGNS; PACKAGING_PLAN is alone in its group. */
function shown(scope: 'admin' | 'tenant') {
  const admin = scope === 'admin';
  const file: TechnicalFile = {
    categories: [category('DESIGNS', 'TECHNICAL_FILE', 'ADMIN', admin), category('PHOTOS', 'TECHNICAL_FILE', 'ADMIN', admin),
      category('PACKAGING_PLAN', 'PACKAGING', 'ADMIN', admin), category('OWN', 'MANUFACTURER', 'MANUFACTURER', true)],
    documents: [{ id: 1, categoryCode: 'DESIGNS', filename: 'a.pdf', contentType: 'application/pdf', sizeBytes: 1,
      uploadedAt: null, canDelete: admin, migrated: true }],
  };
  TestBed.configureTestingModule({ providers: [{ provide: Api, useValue: { technicalFile: () => of(file), documentUrl: () => '#' } }] });
  const fixture = TestBed.createComponent(TechnicalFileComponent);
  fixture.componentRef.setInput('scope', scope);
  fixture.componentRef.setInput('productId', 1);
  fixture.detectChanges();
  const el = fixture.nativeElement as HTMLElement;
  return { categories: [...el.querySelectorAll('.cat-name')].map(e => e.textContent), groups: el.querySelectorAll('h3').length };
}

describe('technical file', () => {
  it('shows a client the categories with files and those it can upload to, without empty groups', () => {
    expect(shown('tenant')).toEqual({ categories: ['DESIGNS', 'OWN'], groups: 2 });
  });

  it('shows the administrator every category', () => {
    expect(shown('admin')).toEqual({ categories: ['DESIGNS', 'PHOTOS', 'PACKAGING_PLAN', 'OWN'], groups: 3 });
  });
});
