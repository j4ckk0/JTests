import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SavedTest } from '../api.service';
import { DialogsService } from '../shared/dialogs.service';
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

  it('opens File’s export with the tests chosen, and its import', async () => {
    const fixture = TestBed.createComponent(Tests);
    fixture.detectChanges();
    const http = answerSharedState();
    await fixture.whenStable();
    fixture.detectChanges();
    http.expectOne((request) => request.url === 'api/tests').flush(TESTS);
    await fixture.whenStable();
    fixture.detectChanges();
    const page = fixture.nativeElement as HTMLElement;
    const dialogs = TestBed.inject(DialogsService);
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(text)) as HTMLButtonElement;
    expect(button('Export').disabled, 'nothing chosen, nothing to export').toBe(true);
    (page.querySelectorAll('tbody input[type=checkbox]')[1] as HTMLInputElement).click();
    fixture.detectChanges();
    dialogs.exportTests();
    expect(dialogs.open(), 'File ▸ Export tests… starts with what the view has chosen').toEqual({ kind: 'export', chosen: { tests: ['Login'], suites: [] } });
    button('Export 1').click();
    expect(dialogs.open()).toEqual({ kind: 'export', chosen: { tests: ['Login'], suites: [] } });
    button('Import').click();
    expect(dialogs.open()).toEqual({ kind: 'import-tests' });

    dialogs.testsImported();
    fixture.detectChanges();
    await fixture.whenStable();
    http.expectOne((request) => request.url === 'api/tests', 'read again once tests are imported').flush(TESTS);
  });
});
