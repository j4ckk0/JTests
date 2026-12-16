import { HttpHeaders, provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SavedTest } from '../api.service';
import { DialogsService } from '../shared/dialogs.service';
import { SiteSelectionService } from '../site-selection.service';
import { answerSharedState } from '../testing';
import { ExportDialog } from './export-dialog';

const TESTS: SavedTest[] = [
  { name: 'OrderTea', request: 'Order tea', created: '', checks: 1, writtenByHand: false, lastStatus: '', lastRunAt: '', hasPlan: true, editedByHand: false, demoable: true, suites: [] },
  { name: 'Login', request: 'Log in', created: '', checks: 0, writtenByHand: false, lastStatus: '', lastRunAt: '', hasPlan: true, editedByHand: false, demoable: true, suites: [] },
];

describe('ExportDialog', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [ExportDialog], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  /** The dialog opened with those tests and suites chosen, the site's lists answered. */
  async function opened(tests: string[], suites: string[]) {
    // the site worked on, as the server answers it, before the dialog opens on it
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    TestBed.inject(DialogsService).exportTests({ tests, suites });
    const fixture = TestBed.createComponent(ExportDialog);
    fixture.detectChanges();
    http.expectOne((request) => request.url === 'api/tests').flush(TESTS);
    http.expectOne((request) => request.url === 'api/suites').flush([{ name: 'Smoke', title: 'The smoke tests', tests: ['OrderTea'] }]);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(text)) as HTMLButtonElement;
    const box = (name: string) => [...page.querySelectorAll('label')].find((label) => label.textContent?.includes(name))!.querySelector('input') as HTMLInputElement;
    return { fixture, http, page, button, box };
  }

  it('exports what the view had chosen, in the format chosen, the file saved under the name the server gives', async () => {
    const created = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:export');
    const revoke = URL.revokeObjectURL;
    URL.revokeObjectURL = () => undefined;
    const names: string[] = [];
    const saved = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      names.push(this.download);
    });
    const { fixture, http, button, box } = await opened(['Login'], []);
    expect(box('Login').checked).toBe(true);
    expect(box('OrderTea').checked).toBe(false);
    expect(button('Export').textContent?.trim()).toBe('Export 1 test');
    box('Smoke').click();
    box('Maven project').click();
    fixture.detectChanges();
    expect(button('Export').textContent?.trim()).toBe('Export 1 suite and 1 test');
    button('Export').click();
    const download = http.expectOne((request) => request.url === 'api/tests/export');
    expect(download.request.params.get('site')).toBe('shop');
    expect(download.request.params.get('tests')).toBe('Login');
    expect(download.request.params.get('suites')).toBe('Smoke');
    expect(download.request.params.get('format')).toBe('maven');
    download.flush(new Blob(['PK']), { headers: new HttpHeaders({ 'Content-Disposition': 'attachment; filename="shop-tests-maven.zip"' }) });
    expect(created).toHaveBeenCalled();
    expect(names).toEqual(['shop-tests-maven.zip']);
    saved.mockRestore();
    created.mockRestore();
    URL.revokeObjectURL = revoke;
  });

  it('exports a Playwright Test project in TypeScript, as the server names it', async () => {
    const created = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:export');
    const revoke = URL.revokeObjectURL;
    URL.revokeObjectURL = () => undefined;
    const names: string[] = [];
    const saved = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      names.push(this.download);
    });
    const { fixture, http, button, box } = await opened([], ['Smoke']);
    box('Playwright Test project (TypeScript)').click();
    fixture.detectChanges();
    button('Export').click();
    const download = http.expectOne((request) => request.url === 'api/tests/export');
    expect(download.request.params.get('suites')).toBe('Smoke');
    expect(download.request.params.get('format')).toBe('playwright');
    download.flush(new Blob(['PK']), { headers: new HttpHeaders({ 'Content-Disposition': 'attachment; filename="shop-tests-playwright.zip"' }) });
    expect(names).toEqual(['shop-tests-playwright.zip']);
    saved.mockRestore();
    created.mockRestore();
    URL.revokeObjectURL = revoke;
  });

  it('says why the server refuses a Playwright Test project: a test without a plan', async () => {
    const { fixture, http, page, button, box } = await opened([], ['Smoke']);
    box('Playwright Test project (TypeScript)').click();
    fixture.detectChanges();
    button('Export').click();
    const why = 'ByHand has no plan that says what it does: leave it out, or export a Maven or Gradle project.';
    const refused = http.expectOne((request) => request.url === 'api/tests/export');
    expect(refused.request.params.get('format')).toBe('playwright');
    refused.flush(new Blob([JSON.stringify({ error: why })]), { status: 400, statusText: 'Bad Request' });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.querySelector('[role=alert]')?.textContent).toContain(why);
    });
  });

  it('writes a ready-to-run suite, held open meanwhile, then says where while the browser downloads it from there', async () => {
    const downloaded: string[] = [];
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      downloaded.push(this.getAttribute('href') + ' as ' + this.download);
    });
    const { fixture, http, page, button, box } = await opened([], ['Smoke']);
    box("Ready-to-run suite (this computer's platform)").click();
    fixture.detectChanges();
    button('Export').click();
    fixture.detectChanges();
    const written = http.expectOne('api/tests/export/runnable');
    expect(written.request.body).toEqual({ site: 'shop', tests: [], suites: ['Smoke'] });
    expect(page.textContent).toContain('Writing the ready-to-run suite');
    expect(button('Close').disabled, 'held open while the server writes it').toBe(true);
    expect((page.querySelector('.dialog-head button') as HTMLButtonElement).disabled).toBe(true);
    written.flush({ file: '/home/alice/.jtests/exports/shop-Smoke-linux.tar.gz', fileName: 'shop-Smoke-linux.tar.gz', size: 151_000_000, platform: 'linux' });
    fixture.detectChanges();
    expect(downloaded).toEqual(['api/tests/export/file?name=shop-Smoke-linux.tar.gz as shop-Smoke-linux.tar.gz']);
    expect(page.querySelector('[role=status]')?.textContent).toContain('Written to /home/alice/.jtests/exports/shop-Smoke-linux.tar.gz (151 MB)');
    expect(button('Close').disabled).toBe(false);
    click.mockRestore();
  });

  it('says why an export is refused', async () => {
    const { fixture, http, page, button } = await opened(['OrderTea'], []);
    button('Export').click();
    http
      .expectOne((request) => request.url === 'api/tests/export')
      .flush(new Blob(['{"error":"This site has no test OrderTea."}']), { status: 409, statusText: 'Conflict' });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.querySelector('[role=alert]')?.textContent).toContain('This site has no test OrderTea.');
    });
  });
});
