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
    expect(page.querySelector('.confirm')?.textContent).toContain('Delete 2 runs? Their screenshots go too');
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
});
