import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { SavedTest } from '../api.service';
import { BuildDraftService } from '../build/build-draft.service';
import { DialogsService } from '../shared/dialogs.service';
import { SiteSelectionService } from '../site-selection.service';
import { answerSharedState } from '../testing';
import { TestDetail } from './test-detail';
import { Tests } from './tests';

const TESTS: SavedTest[] = [
  { name: 'OrderTea', request: 'Order tea', created: '2026-12-06T10:00:00Z', checks: 1, writtenByHand: false, lastStatus: 'passed', lastRunAt: '2026-12-06T10:05:00Z', hasPlan: true, editedByHand: false, demoable: true, suites: [] },
  { name: 'Login', request: 'Log in', created: '2026-12-06T10:00:00Z', checks: 0, writtenByHand: false, lastStatus: '', lastRunAt: '', hasPlan: false, editedByHand: false, demoable: false, suites: [] },
];

describe('Tests', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter(
          [
            { path: 'tests', component: Tests, children: [{ path: '', component: TestDetail }, { path: ':name', component: TestDetail }] },
            { path: 'runs/:id', children: [] },
            { path: 'suites/:name', children: [] },
            { path: 'build', children: [] },
          ],
          withComponentInputBinding(),
        ),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }),
  );

  /** Tests opened at that address, the site's tests answered; a test shown, its file, suites and plan too. */
  async function opened(url: string) {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    http.match((request) => request.url === 'api/tests').forEach((request) => request.flush(TESTS));
    http.match((request) => request.url === 'api/tests/source').forEach((request) => request.flush({ name: 'OrderTea', source: 'class OrderTea {}' }));
    http.match((request) => request.url === 'api/suites').forEach((request) => request.flush([]));
    http.match((request) => request.url === 'api/tests/plan').forEach((request) => request.flush({ hasLogin: false, loginStep: 0, firstStepNumber: 2, loginByHand: false, url: 'https://shop.example/', steps: [] }));
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;
    return { harness, http, page, button };
  }

  it('lists the site’s tests with their last result, and runs the ones checked', async () => {
    const { harness, http, page, button } = await opened('/tests');
    const rows = [...page.querySelectorAll('li.checkable .item')].map((row) => [...row.children].map((part) => part.textContent?.trim()));
    expect(rows).toEqual([['OrderTea', 'Order tea', 'passed'], ['Login', 'Log in', 'never run']]);
    expect(page.textContent).toContain('Choose a test in the list');
    expect(page.querySelector('.bulk'), 'nothing checked, nothing to do with them').toBeNull();
    (page.querySelector('li.checkable input') as HTMLInputElement).click();
    harness.detectChanges();
    expect(page.querySelector('.bulk')?.textContent).toContain('1 chosen');
    button('Run 1')?.click();
    expect(http.expectOne('api/runs/start').request.body).toEqual({ site: 'shop', tests: ['OrderTea'], suite: '', watch: false });
  });

  it('shows the test chosen beside the list, which keeps the tests checked; File’s export starts with them, else with it', async () => {
    const { harness, http, page, button } = await opened('/tests');
    const list = page.querySelector('app-list-panel');
    await harness.navigateByUrl('/tests/OrderTea');
    http.match((request) => request.url === 'api/tests').forEach((request) => request.flush(TESTS));
    http.match((request) => request.url === 'api/tests/source').forEach((request) => request.flush({ name: 'OrderTea', source: 'class OrderTea {}' }));
    http.match((request) => request.url === 'api/suites').forEach((request) => request.flush([]));
    http.match((request) => request.url === 'api/tests/plan').forEach((request) => request.flush({ hasLogin: false, loginStep: 0, firstStepNumber: 2, loginByHand: false, url: 'https://shop.example/', steps: [] }));
    harness.detectChanges();
    expect(page.querySelector('app-list-panel'), 'the list is not made again').toBe(list);
    expect(page.querySelector('.detail-head')?.textContent).toContain('OrderTea');
    const actions = [...page.querySelectorAll('.detail-actions button')].map((b) => b.textContent?.trim());
    expect(actions, 'the main action first, Delete last').toEqual(['Run', 'Open in Build', 'Export…', 'Delete']);

    const dialogs = TestBed.inject(DialogsService);
    dialogs.exportTests();
    expect(dialogs.open(), 'none checked: the test shown').toEqual({ kind: 'export', chosen: { tests: ['OrderTea'], suites: [] } });
    dialogs.close();
    (page.querySelectorAll('li.checkable input')[1] as HTMLInputElement).click();
    harness.detectChanges();
    dialogs.exportTests();
    expect(dialogs.open(), 'the tests checked').toEqual({ kind: 'export', chosen: { tests: ['Login'], suites: [] } });
    dialogs.close();
    button('Import tests…')?.click();
    expect(dialogs.open()).toEqual({ kind: 'import-tests' });
  });

  it('opens the test shown in Build', async () => {
    const { harness, http, button } = await opened('/tests/OrderTea');
    button('Open in Build')?.click();
    const chosen = http.expectOne('api/chat/test');
    expect(chosen.request.body).toEqual({ site: 'shop', name: 'OrderTea' });
    chosen.flush({});
    await harness.fixture.whenStable();
    expect(TestBed.inject(BuildDraftService).chosen()).toBe('OrderTea');
    expect(TestBed.inject(Router).url).toBe('/build');
  });

  it('asks again in the page before deleting the tests checked', async () => {
    const { harness, http, page, button } = await opened('/tests');
    for (const box of [...page.querySelectorAll<HTMLInputElement>('li.checkable input')]) box.click();
    harness.detectChanges();
    button('Delete')?.click();
    harness.detectChanges();
    expect(page.querySelector('.confirm')?.textContent).toContain('Delete 2 tests? Their Java files go too.');
    ([...page.querySelectorAll('.confirm button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    http.expectOne((request) => request.url === 'api/tests/delete' && request.body.name === 'OrderTea').flush({});
    http.expectOne((request) => request.url === 'api/tests/delete' && request.body.name === 'Login').flush({});
    http.expectOne((request) => request.url === 'api/tests').flush([]);
    harness.detectChanges();
    expect(page.textContent).toContain('No test yet');
  });
});
