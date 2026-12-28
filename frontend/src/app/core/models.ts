/** Types of the server API (backend records under gr.cecloud.*). */

export type Lang = 'el' | 'en';
export type Role = 'ADMIN' | 'MANUFACTURER';

export interface Text { el: string | null; en: string | null; }

export interface Page<T> { items: T[]; total: number; page: number; size: number; }

export interface Me {
  userId: number;
  username: string;
  role: Role;
  manufacturer: { id: number; businessName: string; language: Lang; termsAccepted: boolean } | null;
}

export interface ClientRow {
  userId: number | null;
  username: string | null;
  locked: boolean;
  manufacturerId: number | null;
  businessName: string | null;
  vatNumber: string | null;
  termsAccepted: boolean | null;
  productCount: number;
}

export interface UserView {
  id: number; username: string; role: Role; locked: boolean; manufacturerId: number | null; migrated: boolean;
}

export interface ManufacturerSave {
  businessName: string; vatNumber: string; taxOffice: string; country: string; city: string;
  postalCode: string; street: string; streetNumber: string; phone: string; language: Lang;
}

export interface Manufacturer extends ManufacturerSave {
  id: number;
  publicId: string;
  hasLogo: boolean;
  hasSignature: boolean;
  termsAccepted: boolean;
  termsAcceptedAt: string | null;
  userId: number | null;
  username: string | null;
  migrated: boolean;
}

export interface FieldDef { code: string; type: 'TEXT' | 'LONG_TEXT'; maxLength: number | null; required: boolean; label: Text; }

export interface DeclarationDefaults { signaturePlace: string | null; fields: Record<string, string>; }

export interface LegalActRef { code: string; name: string; declarationKind: 'CONFORMITY' | 'INCORPORATION'; }
export interface LegalAct extends LegalActRef { inForceToday: boolean; }

export interface ProductSave { name: string; legalActCode: string; standards: string; additionalLegislation: string | null; }

export interface ProductListItem {
  id: number; name: string; legalAct: LegalActRef; standards: string; unitCount: number; documentCount: number;
  migrated: boolean;
}

export interface Product {
  id: number; manufacturerId: number; manufacturerName: string; name: string; legalAct: LegalActRef;
  standards: string; additionalLegislation: string | null; migrated: boolean;
}

export interface Unit {
  id: number; serialNumber: string; typeDesignation: string | null; hasDeclaration: boolean;
  declarationIssueDate: string | null; migrated: boolean;
}

export interface DocCategory {
  code: string; label: Text; group: string; uploadedBy: 'ADMIN' | 'MANUFACTURER'; isPublic: boolean;
  canUpload: boolean; current: boolean;
}

export interface DocItem {
  id: number; categoryCode: string; filename: string; contentType: string; sizeBytes: number;
  uploadedAt: string | null; canDelete: boolean; migrated: boolean;
}

export interface TechnicalFile { categories: DocCategory[]; documents: DocItem[]; }

export interface FormField { code: string; type: 'TEXT' | 'LONG_TEXT'; required: boolean; maxLength: number | null; label: Text; }

export interface TemplateInfo {
  legalActCode: string; legalActName: string; declarationKind: 'CONFORMITY' | 'INCORPORATION'; version: number;
  validFrom: string; validTo: string | null; title: Text; fields: FormField[];
}

export interface Declaration {
  unitId: number; productId: number; productName: string; serialNumber: string; typeDesignation: string | null;
  issueDate: string; productionDate: string; signatoryName: string; signaturePlace: string;
  beneficiaryName: string | null; fields: Record<string, string>; template: TemplateInfo; migrated: boolean;
}

export interface DeclarationSave {
  issueDate: string; productionDate: string; signatoryName: string; signaturePlace: string;
  beneficiaryName: string | null; fields: Record<string, string>;
}

export interface Terms { html: string; accepted: boolean; }

export interface PublicUnit {
  productName: string; serialNumber: string; typeDesignation: string | null; hasDeclaration: boolean;
  groups: { categoryCode: string; label: Text; files: { id: number; filename: string }[] }[];
}

export type MigrationSource = 'V2' | 'OLD';

export interface MigrationRow {
  entity: string; added: number; updated: number; existing: number; leftOut: number; pending: number;
}

export interface MigrationRun {
  source: MigrationSource; dryRun: boolean; state: 'RUNNING' | 'DONE' | 'FAILED'; startedAt: string;
  finishedAt: string | null; rows: MigrationRow[]; issues: { entity: string; legacyId: string; reason: string }[];
}

export interface MigrationStatus { sources: { source: MigrationSource; available: boolean }[]; run: MigrationRun | null; }

/** Server error body (RFC 9457 ProblemDetail). */
export interface Problem { status: number; title?: string; detail?: string; code?: string; fields?: Record<string, string>; }
