// Browser walk-through on the dev servers (frontend :4310 → backend :18180), with the installed Chrome.
// Administrator: create a client (login + business), declaration defaults, a machine, reserve units, upload a
// user manual. Client: edit a unit, create and complete its declaration, download the PDF. Public QR page.
// Screenshots in light and dark go to v3/screenshots/. Fails on any console error or page error.
// Only synthetic data appears in screenshots (lists are filtered to the client created here), and that client
// is deleted at the end.
// Usage: node e2e/walkthrough.mjs [baseUrl]   (env: CHROME, ADMIN_USER, ADMIN_PASS)
import { chromium } from 'playwright-core';
import { mkdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const BASE = process.argv[2] ?? 'http://localhost:4310';
const CHROME = process.env.CHROME ?? 'C:/Program Files/Google/Chrome/Application/chrome.exe';
const ADMIN = process.env.ADMIN_USER ?? 'admin';
const ADMIN_PASS = process.env.ADMIN_PASS ?? 'dev-Passw0rd-2026';
const OUT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../../screenshots');
mkdirSync(OUT, { recursive: true });

const stamp = Date.now().toString(36);
const CLIENT = `demo-${stamp}`;
const CLIENT_PASS = 'Demo-Passw0rd-2026';
const BUSINESS = 'Δοκιμαστική Μηχανουργική ΑΕ';
const PRODUCT = 'Ανυψωτική πλατφόρμα ΑΠ-1';

const errors = [];
const browser = await chromium.launch({ executablePath: CHROME, headless: true });
const context = await browser.newContext({ viewport: { width: 1440, height: 900 }, locale: 'el-GR', acceptDownloads: true });
const page = await context.newPage();
page.on('console', m => { if (m.type() === 'error') errors.push(`console: ${m.text()}`); });
page.on('pageerror', e => errors.push(`page: ${e.message}`));

const shots = [];
async function shot(name) {
  await page.waitForLoadState('networkidle');
  await page.evaluate(() => window.scrollTo(0, 0));
  await page.waitForTimeout(350);
  const file = path.join(OUT, `${(shots.length + 1).toString().padStart(2, '0')}-${name}-light.png`);
  await page.screenshot({ path: file, fullPage: true });
  shots.push({ name, url: page.url(), file });
  console.log('  shot', path.basename(file));
}
async function step(title, fn) {
  process.stdout.write(`- ${title}\n`);
  await fn();
}
const dialog = () => page.locator('mat-dialog-container');
async function fill(scope, name, value) { await scope.locator(`[name="${name}"]`).fill(value); }

try {
  await step('login page', async () => {
    await page.goto(`${BASE}/login`);
    await page.locator('input[name="username"]').waitFor();
    await shot('login');
  });

  await step('administrator logs in', async () => {
    await fill(page, 'username', ADMIN);
    await fill(page, 'password', ADMIN_PASS);
    await page.getByRole('button', { name: 'Είσοδος' }).click();
    await page.waitForURL('**/admin/clients');
  });

  await step('creates a client login', async () => {
    await page.getByRole('button', { name: 'Προσθήκη χρήστη' }).click();
    await fill(dialog(), 'username', CLIENT);
    await fill(dialog(), 'password', CLIENT_PASS);
    await dialog().getByRole('button', { name: 'Προσθήκη' }).click();
    await page.waitForURL('**/admin/users/*');
    await shot('admin-new-login');
  });

  await step('…and its business details', async () => {
    const values = { businessName: BUSINESS, vatNumber: '099999999', taxOffice: 'Α΄ ΘΕΣΣΑΛΟΝΙΚΗΣ', street: 'Εγνατίας',
      streetNumber: '1', postalCode: '54627', city: 'Θεσσαλονίκη', country: 'GR', phone: '2310000000' };
    for (const [k, v] of Object.entries(values)) await fill(page, k, v);
    await page.getByRole('button', { name: 'Δημιουργία στοιχείων επιχείρησης' }).click();
    await page.waitForURL('**/admin/manufacturers/*');
  });

  await step('declaration defaults', async () => {
    await fill(page, 'signaturePlace', 'Θεσσαλονίκη');
    await fill(page, 'liftingMachineUsageLocation', 'Εργοστάσιο κατασκευαστή');
    await fill(page, 'accreditedBody', '-');
    await fill(page, 'conformityAssessmentProcedure', 'Εσωτερικός έλεγχος παραγωγής (Παράρτημα VI)');
    await page.locator('form').filter({ has: page.locator('[name="signaturePlace"]') }).getByRole('button', { name: 'Αποθήκευση' }).click();
    await page.getByText('Αποθηκεύτηκε').waitFor();
  });

  await step('adds a machine', async () => {
    await page.getByRole('button', { name: 'Προσθήκη μηχανήματος / προϊόντος' }).click();
    await fill(dialog(), 'name', PRODUCT);
    await dialog().locator('mat-select[name="legalActCode"]').click();
    await page.getByRole('option', { name: /Machinery Regulation\s+MR 2023\/1230 EU/ }).click();
    await fill(dialog(), 'standards', 'EN ISO 12100:2010\nEN 280:2013+A1:2015\nEN 60204-1:2018');
    await dialog().getByRole('button', { name: 'Αποθήκευση' }).click();
    await page.waitForURL('**/admin/products/*');
  });

  await step('reserves 3 serial numbers and uploads a user manual', async () => {
    await page.getByRole('button', { name: 'Δέσμευση' }).click();
    await fill(dialog(), 'count', '3');
    await dialog().getByRole('button', { name: 'Δέσμευση' }).click();
    await page.getByText('Δεσμεύτηκαν 3 σειριακοί αριθμοί').waitFor();
    const manualRow = page.locator('tr.category').filter({ hasText: 'Εγχειρίδιο χρήσης' }).first();
    const [chooser] = await Promise.all([page.waitForEvent('filechooser'), manualRow.getByRole('button', { name: 'Μεταφόρτωση' }).click()]);
    await chooser.setFiles({ name: 'Εγχειρίδιο χρήσης ΑΠ-1.pdf', mimeType: 'application/pdf', buffer: Buffer.from('%PDF-1.4\n% demo manual\n') });
    await page.getByRole('link', { name: 'Εγχειρίδιο χρήσης ΑΠ-1.pdf' }).first().waitFor();
    await shot('admin-product');
  });

  const productUrl = page.url();
  await step('client list and business page', async () => {
    await page.goto(`${BASE}/admin/clients`);
    await page.locator('input[matinput]').first().fill(CLIENT);
    await page.getByText(BUSINESS).waitFor();
    await shot('admin-clients');
    await page.getByText(BUSINESS).click();
    await page.waitForURL('**/admin/manufacturers/*');
    await shot('admin-manufacturer');
  });
  const manufacturerUrl = page.url();

  await step('administrator logs out', async () => {
    await page.locator('button.user').click();
    await page.getByRole('menuitem', { name: 'Αποσύνδεση' }).click();
    await page.waitForURL('**/login');
  });

  await step('client logs in (username in another case)', async () => {
    await fill(page, 'username', CLIENT.toUpperCase());
    await fill(page, 'password', CLIENT_PASS);
    await page.getByRole('button', { name: 'Είσοδος' }).click();
    await page.waitForURL('**/app/products');
    await page.getByText(PRODUCT).waitFor();
    await shot('client-products');
  });

  let unitUrl = '';
  await step('edits a unit and creates its declaration', async () => {
    await page.getByText(PRODUCT).click();
    await page.waitForURL('**/app/products/*');
    await page.locator('tbody tr').filter({ has: page.locator('td.mono') }).first().getByRole('button', { name: 'Αλλαγή τύπου και αριθμού σειράς' }).click();
    await fill(dialog(), 'typeDesignation', 'ΑΠ-1');
    await fill(dialog(), 'serialNumber', 'AP1-2026-0001');
    await dialog().getByRole('button', { name: 'Αποθήκευση' }).click();
    await page.getByText('AP1-2026-0001').waitFor();
    await page.locator('tr').filter({ hasText: 'AP1-2026-0001' }).getByRole('button', { name: 'Δημιουργία δήλωσης' }).click();
    await page.waitForURL('**/app/units/*/declaration');
    unitUrl = page.url();
  });

  await step('completes the declaration and downloads the PDF', async () => {
    await fill(page, 'signatoryName', 'Γεώργιος Παπαδόπουλος');
    await page.getByRole('button', { name: 'Αποθήκευση' }).click();
    await page.getByText('Η δήλωση αποθηκεύτηκε').waitFor();
    await shot('client-declaration');
    const [download] = await Promise.all([page.waitForEvent('download'), page.getByRole('link', { name: 'Λήψη PDF' }).click()]);
    const pdf = path.join(OUT, 'walkthrough-declaration.pdf');
    await download.saveAs(pdf);
    console.log('  pdf', path.basename(pdf));
    await page.goBack();
  });

  await step('client product page with declaration', async () => {
    await page.goto(unitUrl.replace(/\/app\/units\/.*$/, '/app/products'));
    await page.getByText(PRODUCT).click();
    await page.getByText('AP1-2026-0001').waitFor();
    await shot('client-product');
  });

  let publicUrl = '';
  await step('public QR page (legacy address)', async () => {
    const unitId = unitUrl.match(/units\/(\d+)\//)[1];
    const productId = page.url().match(/products\/(\d+)/)[1];
    const me = await page.evaluate(() => fetch('/api/auth/me').then(r => r.json()));
    // the QR code address: the manufacturer's public id comes from the administrator's view
    publicUrl = `/public-ui/users/{publicId}/machines/${productId}/serial-numbers/${unitId}`;
    globalThis.__ids = { unitId, productId, manufacturerId: me.manufacturer.id };
  });

  await step('administrator: public id, QR page, then deletes the client', async () => {
    await page.locator('button.user').click();
    await page.getByRole('menuitem', { name: 'Αποσύνδεση' }).click();
    await fill(page, 'username', ADMIN);
    await fill(page, 'password', ADMIN_PASS);
    await page.getByRole('button', { name: 'Είσοδος' }).click();
    await page.waitForURL('**/admin/clients');
    const m = await page.evaluate(id => fetch(`/api/admin/manufacturers/${id}`).then(r => r.json()), globalThis.__ids.manufacturerId);
    publicUrl = publicUrl.replace('{publicId}', m.publicId);
    const anon = await browser.newContext({ viewport: { width: 420, height: 860 }, locale: 'el-GR', isMobile: true });
    const p2 = await anon.newPage();
    p2.on('console', msg => { if (msg.type() === 'error') errors.push(`console (public): ${msg.text()}`); });
    p2.on('pageerror', e => errors.push(`page (public): ${e.message}`));
    for (const scheme of ['light', 'dark']) {
      await p2.emulateMedia({ colorScheme: scheme });
      await p2.goto(`${BASE}${publicUrl}`);
      await p2.getByText('AP1-2026-0001').waitFor();
      await p2.waitForLoadState('networkidle');
      await p2.screenshot({ path: path.join(OUT, `90-public-unit-${scheme}.png`), fullPage: true });
    }
    await anon.close();
    console.log('  shot 90-public-unit-{light,dark}.png');

    // dark versions of the screens visited above (light was the default)
    await page.emulateMedia({ colorScheme: 'dark' });
    for (const s of shots.filter(s => !s.name.startsWith('client') && s.name !== 'login' && s.name !== 'admin-new-login')) {
      await page.goto(s.url);
      if (s.name === 'admin-clients') { await page.locator('input[matinput]').first().fill(CLIENT); await page.getByText(BUSINESS).waitFor(); }
      await page.waitForLoadState('networkidle');
      await page.waitForTimeout(350);
      await page.screenshot({ path: s.file.replace('-light.png', '-dark.png'), fullPage: true });
    }
    await page.emulateMedia({ colorScheme: 'light' });
    void productUrl; void manufacturerUrl;
  });

  await step('dark: client screens and login', async () => {
    await page.locator('button.user').click();
    await page.getByRole('menuitem', { name: 'Αποσύνδεση' }).click();
    await page.emulateMedia({ colorScheme: 'dark' });
    await page.waitForURL('**/login');
    await page.waitForTimeout(300);
    await page.screenshot({ path: shots.find(s => s.name === 'login').file.replace('-light', '-dark'), fullPage: true });
    await fill(page, 'username', CLIENT);
    await fill(page, 'password', CLIENT_PASS);
    await page.getByRole('button', { name: 'Είσοδος' }).click();
    await page.waitForURL('**/app/products');
    for (const s of shots.filter(s => s.name.startsWith('client'))) {
      await page.goto(s.url);
      await page.waitForLoadState('networkidle');
      await page.waitForTimeout(400);
      await page.screenshot({ path: s.file.replace('-light.png', '-dark.png'), fullPage: true });
    }
    await page.emulateMedia({ colorScheme: 'light' });
    await page.locator('button.user').click();
    await page.getByRole('menuitem', { name: 'Αποσύνδεση' }).click();
    await page.waitForURL('**/login');
  });

  await step('cleanup: administrator deletes the client', async () => {
    await fill(page, 'username', ADMIN);
    await fill(page, 'password', ADMIN_PASS);
    await page.getByRole('button', { name: 'Είσοδος' }).click();
    await page.waitForURL('**/admin/clients');
    await page.goto(manufacturerUrl);
    await page.getByRole('button', { name: 'Διαγραφή χρήστη' }).click();
    await dialog().getByRole('button', { name: 'Διαγραφή' }).click();
    await page.waitForURL('**/admin/clients');
    await page.getByText('Διαγράφηκε').waitFor();
  });
} catch (e) {
  errors.push(`step failed: ${e.message.split('\n')[0]}`);
  await page.screenshot({ path: path.join(OUT, 'FAILED.png'), fullPage: true }).catch(() => {});
} finally {
  await cleanup(process.env.CLEANUP_PREFIX ?? CLIENT).catch(e => errors.push(`cleanup: ${e.message}`));
  await browser.close();
}

/** Deletes the clients created by this run through the API (also when a step failed). */
async function cleanup(prefix) {
  const ctx = await browser.newContext();
  const req = ctx.request;
  const xsrf = async () => (await ctx.cookies()).find(c => c.name === 'XSRF-TOKEN')?.value ?? '';
  await req.get(`${BASE}/api/auth/me`);
  const login = await req.post(`${BASE}/api/auth/login`, { headers: { 'X-XSRF-TOKEN': await xsrf() },
    data: { username: ADMIN, password: ADMIN_PASS } });
  if (!login.ok()) throw new Error('admin login failed');
  const list = await (await req.get(`${BASE}/api/admin/clients?q=${encodeURIComponent(prefix)}&size=100`)).json();
  for (const c of list.items.filter(c => c.username?.startsWith(prefix))) {
    const r = await req.delete(`${BASE}/api/admin/users/${c.userId}`, { headers: { 'X-XSRF-TOKEN': await xsrf() } });
    console.log(`  cleanup: deleted ${c.username} (${r.status()})`);
  }
  await ctx.close();
}

if (errors.length) {
  console.error(`\nFAILED (${errors.length}):\n  ` + errors.join('\n  '));
  process.exit(1);
}
console.log(`\nOK: ${shots.length * 2 + 2} screenshots in ${OUT}`);
