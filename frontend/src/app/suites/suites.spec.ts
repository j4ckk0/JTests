import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { SavedTest, TestSuite } from '../api.service';
import { DialogsService } from '../shared/dialogs.service';
import { SiteSelectionService } from '../site-selection.service';
import { answerSharedState } from '../testing';
import { SuiteDetail } from './suite-detail';
import { Suites } from './suites';

const SMOKE: TestSuite = { name: 'Smoke', title: 'The smoke tests', tests: ['OrderTea'] };
const TESTS: SavedTest[] = ['OrderTea', 'Login'].map((name) => ({
  name, request: name, created: '', checks: 1, writtenByHand: false, lastStatus: '', lastRunAt: '', hasPlan: true, editedByHand: false, demoable: true, suites: [],
}));

describe('Suites', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter(
          [{ path: 'suites', component: Suites, children: [{ path: '', component: SuiteDetail }, { path: ':name', component: SuiteDetail }] }],
          withComponentInputBinding(),
        ),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }),
  );

  /** Suites opened at that address, the site's suites and tests answered. */
  async function opened(url: string) {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    http.expectOne((request) => request.url === 'api/suites').flush([SMOKE]);
    http.expectOne((request) => request.url === 'api/tests').flush(TESTS);
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;
    return { harness, http, page, button };
  }

  it('shows the suite chosen beside the list, which stays as it is', async () => {
    const { harness, http, page, button } = await opened('/suites');
    expect(page.textContent).toContain('Choose a suite in the list');
    const list = page.querySelector('app-list-panel');
    const row = page.querySelector('a.item') as HTMLAnchorElement;
    expect(row.textContent).toContain('The smoke tests · 1 test');

    await harness.navigateByUrl('/suites/Smoke');
    http.expectOne((request) => request.url === 'api/tests/source').flush({ name: 'Smoke', source: '@Suite class Smoke {}' });
    harness.detectChanges();
    expect(page.querySelector('app-list-panel'), 'the list is not made again').toBe(list);
    expect(page.querySelector('a.item')?.classList).toContain('chosen');
    expect(page.querySelector('.detail-head')?.textContent).toContain('Smoke');
    const actions = [...page.querySelectorAll('.detail-actions button')].map((b) => b.textContent?.trim());
    expect(actions, 'the main action first, Delete last').toEqual(['Run', 'Export…', 'Delete']);

    const dialogs = TestBed.inject(DialogsService);
    button('Export…')?.click();
    expect(dialogs.open()).toEqual({ kind: 'export', chosen: { tests: [], suites: ['Smoke'] } });
    dialogs.close();
    dialogs.exportTests();
    expect(dialogs.open(), 'File ▸ Export tests… starts with the suite shown').toEqual({ kind: 'export', chosen: { tests: [], suites: ['Smoke'] } });
  });

  it('asks again in the page before deleting a suite', async () => {
    const { harness, http, page, button } = await opened('/suites/Smoke');
    http.expectOne((request) => request.url === 'api/tests/source').flush({ name: 'Smoke', source: '' });
    harness.detectChanges();
    button('Delete')?.click();
    harness.detectChanges();
    expect(page.querySelector('.confirm')?.textContent).toContain('Delete the suite Smoke? Its tests stay.');
    button('Keep it')?.click();
    harness.detectChanges();
    expect(page.querySelector('.confirm')).toBeNull();

    button('Delete')?.click();
    harness.detectChanges();
    ([...page.querySelectorAll('.confirm button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    http.expectOne('api/suites/delete').flush({});
    http.expectOne((request) => request.url === 'api/suites').flush([]);
    http.expectOne((request) => request.url === 'api/tests').flush(TESTS);
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/suites');
  });

  it('makes a new suite of the tests Tests chose, once the server takes its name', async () => {
    const { harness, http, page, button } = await opened('/suites/new?tests=OrderTea');
    expect(page.querySelector('.detail-head')?.textContent).toContain('New suite');
    expect(page.querySelector('.pick ol')?.textContent).toContain('OrderTea');
    const name = page.querySelector('app-name-field input') as HTMLInputElement;
    name.value = 'Smoke';
    name.dispatchEvent(new Event('input'));
    harness.detectChanges();
    expect(button('Create suite')?.disabled, 'not before the server answered').toBe(true);
    const taken = await vi.waitFor(() => http.expectOne((request) => request.url === 'api/chat/name'));
    taken.flush({ refusal: 'This site already has a test or suite named Smoke.' });
    harness.detectChanges();
    expect(page.querySelector('.field-error')?.textContent).toContain('already has a test or suite named Smoke');
    expect(button('Create suite')?.disabled).toBe(true);

    name.value = 'Checkout';
    name.dispatchEvent(new Event('input'));
    (await vi.waitFor(() => http.expectOne((request) => request.url === 'api/chat/name'))).flush({ refusal: null });
    harness.detectChanges();
    button('Create suite')?.click();
    const saved = http.expectOne('api/suites/save');
    expect(saved.request.body, 'a creation, which the server refuses under a name the site has').toEqual({
      site: 'shop', name: 'Checkout', title: '', tests: ['OrderTea'], create: true,
    });
    saved.flush({ name: 'Checkout', title: '', tests: ['OrderTea'] });
    http.expectOne((request) => request.url === 'api/suites').flush([SMOKE, { name: 'Checkout', title: '', tests: ['OrderTea'] }]);
    http.expectOne((request) => request.url === 'api/tests').flush(TESTS);
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/suites/Checkout');
    http.match((request) => request.url === 'api/tests/source').forEach((request) => request.flush({ name: 'Checkout', source: '' }));

    // + New suite again: an empty form, nothing of the suite just made
    await harness.navigateByUrl('/suites/new');
    harness.detectChanges();
    expect((page.querySelector('app-name-field input') as HTMLInputElement).value).toBe('');
    expect(page.querySelector('.pick ol')?.textContent).toContain('Add tests from the list');
    expect(button('Create suite')?.disabled).toBe(true);
  });

  it('keeps a suite’s title being typed when the list is read again, and says when a name cannot be checked', async () => {
    const { harness, http, page, button } = await opened('/suites/Smoke');
    http.expectOne((request) => request.url === 'api/tests/source').flush({ name: 'Smoke', source: '' });
    harness.detectChanges();
    const title = page.querySelector('label.field input') as HTMLInputElement;
    title.value = 'The quick smoke tests';
    title.dispatchEvent(new Event('input'));
    harness.detectChanges();
    TestBed.inject(DialogsService).testsImported();
    harness.detectChanges();
    http.expectOne((request) => request.url === 'api/suites').flush([{ ...SMOKE }]);
    http.expectOne((request) => request.url === 'api/tests').flush(TESTS);
    harness.detectChanges();
    expect((page.querySelector('label.field input') as HTMLInputElement).value, 'what is typed is kept').toBe('The quick smoke tests');
    expect(page.textContent).toContain('Not saved yet.');

    await harness.navigateByUrl('/suites/new');
    harness.detectChanges();
    const name = page.querySelector('app-name-field input') as HTMLInputElement;
    name.value = 'Checkout';
    name.dispatchEvent(new Event('input'));
    (await vi.waitFor(() => http.expectOne((request) => request.url === 'api/chat/name'))).flush('down', { status: 502, statusText: 'Bad Gateway' });
    harness.detectChanges();
    expect(page.querySelector('.field-error')?.textContent).toContain('The name could not be checked');
    expect(button('Create suite')?.disabled).toBe(true);
  });

  it('exports or deletes the suites checked, those the filter shows only', async () => {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/suites/Smoke');
    const NIGHTLY: TestSuite = { name: 'Nightly', title: 'Every night', tests: ['Login'] };
    http.expectOne((request) => request.url === 'api/suites').flush([SMOKE, NIGHTLY]);
    http.expectOne((request) => request.url === 'api/tests').flush(TESTS);
    http.match((request) => request.url === 'api/tests/source').forEach((request) => request.flush({ name: 'Smoke', source: '' }));
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    const button = (text: string) => [...page.querySelectorAll('.bulk button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;
    page.querySelector<HTMLInputElement>('app-check-all input')!.click();
    harness.detectChanges();
    expect(page.querySelector('.bulk')?.textContent).toContain('2 chosen');
    button('Export…')?.click();
    expect(TestBed.inject(DialogsService).open()).toEqual({ kind: 'export', chosen: { tests: [], suites: ['Smoke', 'Nightly'] } });
    TestBed.inject(DialogsService).close();

    button('Delete')?.click();
    harness.detectChanges();
    expect(page.querySelector('.confirm')?.textContent).toContain('Delete 2 suites? Their tests stay.');
    ([...page.querySelectorAll('.confirm button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    http.expectOne((request) => request.url === 'api/suites/delete' && request.body.name === 'Smoke').flush({});
    http.expectOne((request) => request.url === 'api/suites/delete' && request.body.name === 'Nightly').flush({});
    http.expectOne((request) => request.url === 'api/suites').flush([]);
    http.expectOne((request) => request.url === 'api/tests').flush(TESTS);
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url, 'the suite shown was among them').toBe('/suites');
  });
});
