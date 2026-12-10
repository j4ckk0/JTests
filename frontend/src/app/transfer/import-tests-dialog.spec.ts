import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { ImportReport } from '../api.service';
import { DialogsService } from '../shared/dialogs.service';
import { SiteSelectionService } from '../site-selection.service';
import { answerSharedState } from '../testing';
import { ImportTestsDialog } from './import-tests-dialog';

describe('ImportTestsDialog', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [ImportTestsDialog], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  it('imports a JTests file after its preview, Java written by hand only once trusted, held open while it imports', async () => {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const dialogs = TestBed.inject(DialogsService);
    dialogs.importTests();
    const fixture = TestBed.createComponent(ImportTestsDialog);
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement;
    expect(page.textContent).toContain('A JTests file');
    expect(button('Choose a JTests file…')).toBeDefined();

    const text = '{"format": "jtests-tests"}';
    const picker = page.querySelector('input[type=file]') as HTMLInputElement;
    Object.defineProperty(picker, 'files', { value: [new File([text], 'staging-tests.jtests.json')], configurable: true });
    picker.dispatchEvent(new Event('change'));
    const preview = await vi.waitFor(() => http.expectOne('api/tests/import/preview'));
    expect(preview.request.body).toEqual({ site: 'shop', file: text, replace: false, trustHandWritten: false });
    fixture.detectChanges();
    expect(button('Close').disabled, 'held open while the server reads the file').toBe(true);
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
    expect(button('Another file…')).toBeDefined();

    const trust = [...page.querySelectorAll('label')].find((label) => label.textContent?.includes('I trust where it comes from'));
    (trust!.querySelector('input') as HTMLInputElement).click();
    fixture.detectChanges();
    const replace = [...page.querySelectorAll('label')].find((label) => label.textContent?.includes('replace what this site has'));
    expect((replace!.querySelector('input') as HTMLInputElement).disabled, 'no other choice while a preview is asked').toBe(true);
    const trusted = http.expectOne('api/tests/import/preview');
    expect(trusted.request.body).toEqual({ site: 'shop', file: text, replace: false, trustHandWritten: true });
    trusted.flush({ ...report, tests: [report.tests[0], { ...report.tests[1], action: 'add', reason: '' }] });
    fixture.detectChanges();
    (replace!.querySelector('input') as HTMLInputElement).click();
    http.expectOne('api/tests/import/preview').flush({ ...report, tests: report.tests.map((test) => ({ ...test, action: test.exists ? 'replace' : 'add', reason: '' })) });
    fixture.detectChanges();

    button('Import').click();
    fixture.detectChanges();
    const imported = http.expectOne('api/tests/import');
    expect(imported.request.body).toEqual({ site: 'shop', file: text, replace: true, trustHandWritten: true });
    expect(button('Close').disabled, 'held open while it imports').toBe(true);
    expect((page.querySelector('.dialog-head button') as HTMLButtonElement).disabled).toBe(true);
    imported.flush({ ...report, tests: report.tests.map((test) => ({ ...test, action: test.exists ? 'replace' : 'add', reason: '' })) });
    fixture.detectChanges();
    expect(page.textContent).toContain('replaced');
    expect(dialogs.imported(), 'the views read their tests again').toBe(1);
    button('Close').click();
    expect(dialogs.open()).toBeUndefined();
  });
});
