import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Run } from '../api.service';
import { SiteSelectionService } from '../site-selection.service';
import { answerSharedState } from '../testing';
import { RunDetail } from './run-detail';
import { Runs } from './runs';

const ENDED: Run = {
  id: '20261210-100000-ab12', site: 'shop', title: 'OrderTea', browser: 'chrome', classes: ['OrderTea'], status: 'failed',
  startedAt: '2026-12-10T10:00:00Z', endedAt: '2026-12-10T10:01:00Z', running: '', error: '', passed: 0, failed: 1, skipped: 0,
};
const RUNNING: Run = { ...ENDED, id: '20261210-110000-cd34', title: 'Smoke', status: 'running', endedAt: '', running: 'OrderTea', failed: 0 };

describe('Runs', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'runs', component: Runs, children: [{ path: '', component: RunDetail }, { path: ':id', component: RunDetail }] }], withComponentInputBinding()),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }),
  );

  it('lists the runs, and shows the one chosen beside the list, which stays as it is; a run under way can be stopped', async () => {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/runs');
    http.expectOne((request) => request.url === 'api/runs').flush([RUNNING, ENDED]);
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    const rows = [...page.querySelectorAll('a.item')].map((row) => [...row.children].map((part) => part.textContent?.trim()));
    expect(rows[0][0]).toBe('Smoke');
    expect(rows[0][2]).toBe('running');
    expect(rows[1][1]).toContain('0 passed · 1 failed');
    expect(page.textContent).toContain('Choose a run in the list');
    const list = page.querySelector('app-list-panel');

    await harness.navigateByUrl('/runs/' + RUNNING.id);
    http.expectOne((request) => request.url === 'api/runs/one').flush({ ...RUNNING, results: [], output: [] });
    harness.detectChanges();
    expect(page.querySelector('app-list-panel'), 'the list is not made again').toBe(list);
    expect(page.querySelector('.detail-head')?.textContent).toContain('Smoke');
    expect(page.textContent).toContain('Running OrderTea…');
    ([...page.querySelectorAll('.detail-actions button')].find((b) => b.textContent?.trim() === 'Stop') as HTMLButtonElement).click();
    expect(http.expectOne('api/runs/cancel').request.body).toEqual({ id: RUNNING.id });
  });

  it('deletes the runs checked, never one under way; a run ended is deleted from its page too', async () => {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/runs');
    const OLDER: Run = { ...ENDED, id: '20261209-100000-ef56', title: 'Login' };
    http.expectOne((request) => request.url === 'api/runs').flush([RUNNING, ENDED, OLDER]);
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    const boxes = [...page.querySelectorAll<HTMLInputElement>('li.checkable > input')];
    expect(boxes.map((box) => box.disabled), 'the run under way has none to tick').toEqual([true, false, false]);
    page.querySelector<HTMLInputElement>('app-check-all input')!.click();
    harness.detectChanges();
    expect(page.querySelector('.bulk')?.textContent).toContain('2 chosen');
    ([...page.querySelectorAll('.bulk button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    harness.detectChanges();
    expect(page.querySelector('.confirm')?.textContent).toContain('Delete 2 runs? Their screenshots and traces go too');
    ([...page.querySelectorAll('.confirm button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    http.expectOne((request) => request.url === 'api/runs/delete' && request.body.site === 'shop' && request.body.id === ENDED.id).flush({});
    http.expectOne((request) => request.url === 'api/runs/delete' && request.body.site === 'shop' && request.body.id === OLDER.id).flush({});
    http.expectOne((request) => request.url === 'api/runs').flush([RUNNING]);
    harness.detectChanges();
    expect(page.querySelectorAll('a.item').length).toBe(1);
    expect(page.querySelector('.bulk')).toBeNull();

    await harness.navigateByUrl('/runs/' + OLDER.id);
    http.expectOne((request) => request.url === 'api/runs/one').flush({ ...OLDER, results: [], output: [] });
    harness.detectChanges();
    ([...page.querySelectorAll('.detail-actions button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    harness.detectChanges();
    expect(page.querySelector('.confirm')?.textContent).toContain('Delete the run Login?');
    ([...page.querySelectorAll('.confirm button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    http.expectOne('api/runs/delete').flush({});
    http.expectOne((request) => request.url === 'api/runs').flush([RUNNING]);
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/runs');
  });

  it('shows under a failed step why it failed: the facts, the page then, what the browser told, its trace', async () => {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/runs/' + ENDED.id);
    http.expectOne((request) => request.url === 'api/runs').flush([ENDED]);
    const failed = {
      testClass: 'OrderTea', step: 5, displayName: '5. Save it', status: 'failed', durationMs: 5000,
      message: 'Locator expected to have text "Order saved: Tea"', summary: 'The text was not "Order saved: Tea"',
      waitingFor: 'locator("[role=status]")', trace: 'org.opentest4j.AssertionFailedError: at OrderTea.step05',
      evidence: {
        expected: 'It is saved (expect text "Order saved: Tea")', pageUrl: 'http://shop.test/orders', pageTitle: 'Orders',
        screenshot: 'OrderTea-step-5.png', recording: 'kept', trace: true,
        told: [{ step: 4, kind: 'response.500', text: 'POST http://shop.test/orders' }],
      },
    };
    http.expectOne((request) => request.url === 'api/runs/one').flush({ ...ENDED, results: [failed], output: [], screenshots: [] });
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    const evidence = page.querySelector('.evidence')!;
    expect(evidence.textContent).toContain('ExpectedIt is saved (expect text "Order saved: Tea")');
    expect(evidence.textContent).toContain('What happenedThe text was not "Order saved: Tea"');
    expect(evidence.textContent).toContain('The page thenOrders · http://shop.test/orders');
    expect(evidence.textContent).toContain("What the browser told (1 line)");
    expect(evidence.textContent).toContain('POST http://shop.test/orders');
    expect(evidence.querySelector('img')?.getAttribute('src')).toContain('name=OrderTea-step-5.png');
    expect(evidence.querySelector('a[download][href^="api/runs/trace"]')?.getAttribute('href')).toBe(
      'api/runs/trace?site=shop&id=' + ENDED.id + '&test=OrderTea');

    const tab = { opener: {}, location: { href: '' }, close: () => undefined } as unknown as Window;
    const open = vi.spyOn(window, 'open').mockReturnValue(tab);
    ([...evidence.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Show the trace') as HTMLButtonElement).click();
    const shown = http.expectOne('api/runs/trace/show');
    expect(shown.request.body).toEqual({ site: 'shop', id: ENDED.id, test: 'OrderTea' });
    shown.flush({ url: 'http://127.0.0.1:40123/index.html?trace=x' });
    expect(open).toHaveBeenCalledWith('', '_blank');
    expect(tab.location.href).toBe('http://127.0.0.1:40123/index.html?trace=x');
    expect(tab.opener).toBeNull();
    open.mockRestore();

    // a run from before JTests kept them: neither "no trace" nor "the browser told nothing", which would not be so
    const old = { ...failed, evidence: { ...failed.evidence, recording: 'none', trace: false, told: [], pageUrl: '', pageTitle: '' } };
    await harness.navigateByUrl('/runs/20261201-100000-zz99');
    http.expectOne((request) => request.url === 'api/runs/one').flush({ ...ENDED, id: '20261201-100000-zz99', results: [old], output: [] });
    harness.detectChanges();
    const none = page.querySelector('.evidence')!.textContent!;
    expect(none).toContain('No trace nor browser log for this step');
    expect(none).not.toContain('No trace: the failure came');
    expect(none).not.toContain('The browser told nothing');
    expect(none).toContain('The text was not "Order saved: Tea"');
  });

  it('reads a stopped run again until the trace of its failure is scrubbed, then stops reading', async () => {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/runs/' + ENDED.id);
    http.expectOne((request) => request.url === 'api/runs').flush([ENDED]);
    const failed = {
      testClass: 'OrderTea', step: 5, displayName: '5. Save it', status: 'failed', durationMs: 5000, message: 'failed',
      evidence: { expected: '', pageUrl: '', pageTitle: '', recording: 'pending', trace: false, told: [] },
    };
    const stopped = { ...ENDED, status: 'cancelled', results: [failed], output: [], screenshots: [] };
    http.expectOne((request) => request.url === 'api/runs/one').flush(stopped);
    await new Promise((done) => setTimeout(done, 1100));
    const kept = { ...failed, evidence: { ...failed.evidence, recording: 'kept', trace: true } };
    http.expectOne((request) => request.url === 'api/runs/one').flush({ ...stopped, results: [kept] });
    await new Promise((done) => setTimeout(done, 1100));
    http.expectNone((request) => request.url === 'api/runs/one');
  });
});
