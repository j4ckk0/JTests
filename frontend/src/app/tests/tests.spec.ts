import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { HttpHeaders } from '@angular/common/http';
import { ImportReport, SavedTest } from '../api.service';
import { answerSharedState } from '../testing';
import { Tests } from './tests';

const TESTS: SavedTest[] = [
  { name: 'OrderTea', request: 'Order tea', created: '2026-12-06T10:00:00Z', checks: 1, writtenByHand: false, lastStatus: 'passed', lastRunAt: '2026-12-06T10:05:00Z', hasPlan: true, editedByHand: false, demoable: true },
  { name: 'Login', request: 'Log in', created: '2026-12-06T10:00:00Z', checks: 0, writtenByHand: false, lastStatus: '', lastRunAt: '', hasPlan: false, editedByHand: false, demoable: false },
];

describe('Tests', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [Tests], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  it('lists the site’s tests with their checks and last result, and runs the ones chosen', async () => {
    const fixture = TestBed.createComponent(Tests);
    fixture.detectChanges();
    const http = answerSharedState();
    await fixture.whenStable();
    fixture.detectChanges();
    http.expectOne((request) => request.url === 'api/tests').flush(TESTS);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const rows = page.querySelectorAll('tbody tr');
    expect(rows.length).toBe(2);
    expect(rows[0].textContent).toContain('passed');
    expect(rows[1].textContent).toContain('none');
    (rows[0].querySelector('input[type=checkbox]') as HTMLInputElement).click();
    fixture.detectChanges();
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith('Run'))?.click();
    expect(http.expectOne('api/runs/start').request.body).toEqual({ site: 'shop', tests: ['OrderTea'], suite: '', watch: false });
  });

  it('exports the chosen tests in the format chosen, the file saved under the name the server gives', async () => {
    const created = vi.spyOn(URL, 'createObjectURL').mockReturnValue('blob:export');
    URL.revokeObjectURL ??= () => undefined;
    const saved = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) {
      expect(this.download).toBe('shop-tests-maven.zip');
    });
    const fixture = TestBed.createComponent(Tests);
    fixture.detectChanges();
    const http = answerSharedState();
    await fixture.whenStable();
    fixture.detectChanges();
    http.expectOne((request) => request.url === 'api/tests').flush(TESTS);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    (page.querySelectorAll('tbody input[type=checkbox]')[1] as HTMLInputElement).click();
    const format = page.querySelector('select[aria-label="Export as"]') as HTMLSelectElement;
    format.value = 'maven';
    format.dispatchEvent(new Event('change'));
    fixture.detectChanges();
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith('Export'))?.click();
    const download = http.expectOne((request) => request.url === 'api/tests/export');
    expect(download.request.params.get('site')).toBe('shop');
    expect(download.request.params.get('tests')).toBe('Login');
    expect(download.request.params.get('suites')).toBe('');
    expect(download.request.params.get('format')).toBe('maven');
    download.flush(new Blob(['PK']), { headers: new HttpHeaders({ 'Content-Disposition': 'attachment; filename="shop-tests-maven.zip"' }) });
    expect(created).toHaveBeenCalled();
    expect(saved).toHaveBeenCalled();
    saved.mockRestore();
    created.mockRestore();
  });

  it('imports a JTests file after its preview, Java written by hand only once trusted', async () => {
    const fixture = TestBed.createComponent(Tests);
    fixture.detectChanges();
    const http = answerSharedState();
    await fixture.whenStable();
    fixture.detectChanges();
    http.expectOne((request) => request.url === 'api/tests').flush(TESTS);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const text = '{"format": "jtests-tests"}';
    const picker = page.querySelector('input[type=file]') as HTMLInputElement;
    Object.defineProperty(picker, 'files', { value: [new File([text], 'staging-tests.jtests.json')], configurable: true });
    picker.dispatchEvent(new Event('change'));
    const preview = await vi.waitFor(() => http.expectOne('api/tests/import/preview'));
    expect(preview.request.body).toEqual({ site: 'shop', file: text, replace: false, trustHandWritten: false });
    const report: ImportReport = {
      fromSite: 'Staging', fromUrl: 'https://staging.shop.example/', jtests: '1.2.1', exportedAt: '2026-12-09T10:00:00Z', handWritten: 1,
      tests: [
        { name: 'OrderTea', request: 'Order tea', handWritten: false, note: '', exists: true, action: 'skip', reason: 'This site has a test OrderTea: it is kept as it is.' },
        { name: 'ByHand', request: '', handWritten: true, note: 'written by hand', exists: false, action: 'skip', reason: 'imported only if you trust where the file comes from.' },
      ],
      suites: [],
    };
    preview.flush(report);
    fixture.detectChanges();
    expect(page.textContent).toContain('Java written by hand');
    expect(page.textContent).toContain('This site has a test OrderTea');
    const trust = [...page.querySelectorAll('label')].find((label) => label.textContent?.includes('I trust where it comes from'));
    (trust!.querySelector('input') as HTMLInputElement).click();
    const trusted = http.expectOne('api/tests/import/preview');
    expect(trusted.request.body).toEqual({ site: 'shop', file: text, replace: false, trustHandWritten: true });
    trusted.flush({ ...report, tests: [report.tests[0], { ...report.tests[1], action: 'add', reason: '' }] });
    fixture.detectChanges();
    const replace = [...page.querySelectorAll('label')].find((label) => label.textContent?.includes('replace what this site has'));
    (replace!.querySelector('input') as HTMLInputElement).click();
    http.expectOne('api/tests/import/preview').flush({ ...report, tests: report.tests.map((test) => ({ ...test, action: test.exists ? 'replace' : 'add', reason: '' })) });
    fixture.detectChanges();
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Import')?.click();
    const imported = http.expectOne('api/tests/import');
    expect(imported.request.body).toEqual({ site: 'shop', file: text, replace: true, trustHandWritten: true });
    imported.flush({ ...report, tests: report.tests.map((test) => ({ ...test, action: test.exists ? 'replace' : 'add', reason: '' })) });
    fixture.detectChanges();
    expect(page.textContent).toContain('replaced');
    http.expectOne((request) => request.url === 'api/tests').flush(TESTS);
  });

  it('says why an export is refused', async () => {
    const fixture = TestBed.createComponent(Tests);
    fixture.detectChanges();
    const http = answerSharedState();
    await fixture.whenStable();
    fixture.detectChanges();
    http.expectOne((request) => request.url === 'api/tests').flush(TESTS);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    (page.querySelector('tbody input[type=checkbox]') as HTMLInputElement).click();
    fixture.detectChanges();
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith('Export'))?.click();
    http
      .expectOne((request) => request.url === 'api/tests/export')
      .flush(new Blob(['{"error":"This site has no test OrderTea."}']), { status: 409, statusText: 'Conflict' });
    await vi.waitFor(() => {
      fixture.detectChanges();
      expect(page.querySelector('[role=alert]')?.textContent).toContain('This site has no test OrderTea.');
    });
  });
});
