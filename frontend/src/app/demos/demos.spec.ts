import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { DemosState, FfmpegState, SavedTest } from '../api.service';
import { BuildDraftService } from '../build/build-draft.service';
import { SiteSelectionService } from '../site-selection.service';
import { answerSharedState } from '../testing';
import { DemoDetail } from './demo-detail';
import { Demos } from './demos';
import { DemosService } from './demos.service';

const GIF = { fileName: 'OrderTea-demo-20261216-101500.gif', test: 'OrderTea', when: '2026-12-16T09:15:00Z', format: 'gif' as const, size: 2_400_000 };
const MP4 = { fileName: 'Elsewhere-demo-20261217-090000.mp4', test: 'Elsewhere', when: '2026-12-17T08:00:00Z', format: 'mp4' as const, size: 800_000 };
const STATE: DemosState = { movies: [MP4, GIF], conversion: null, conversions: ['gif', 'mp4', 'webm'] };
const ORDER_TEA = { name: 'OrderTea', demoable: true } as SavedTest;
const FFMPEG: FfmpegState = {
  inUse: { source: 'path', program: '/usr/bin/ffmpeg', h264: true }, formats: ['gif', 'mp4', 'webm'], chosen: null, downloadSize: null,
  download: { status: 'idle', done: 0, total: 0, failure: null }, buildPage: 'https://example.org/build', whereToGet: 'https://ffmpeg.org/download.html',
};

describe('Demos', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter(
          [
            { path: 'demos', component: Demos, children: [{ path: '', component: DemoDetail }, { path: ':name', component: DemoDetail }, { path: ':name/:format', component: DemoDetail }] },
            { path: 'build', children: [] },
          ],
          withComponentInputBinding(),
        ),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }),
  );

  it('lists every movie, marks the site in use, plays one, converts it, and deletes it', async () => {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/demos');
    http.expectOne('api/demos').flush(STATE);
    http.expectOne((request) => request.url === 'api/tests').flush([ORDER_TEA]);
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    const rows = [...page.querySelectorAll('a.item')].map((row) => row.textContent ?? '');
    expect(rows.length).toBe(2);
    expect(rows[0]).toContain('Elsewhere');
    expect(rows[0]).not.toContain('this site');
    expect(rows[1]).toContain('GIF · 2.4 MB');
    expect(rows[1]).toContain('this site');
    expect(page.querySelector('a.item')?.getAttribute('href'), "its format apart: an address ending in .mp4 is a file's").toBe('/demos/Elsewhere-demo-20261217-090000/mp4');
    expect(rows[0]).toContain('800 kB');

    await harness.navigateByUrl('/demos/OrderTea-demo-20261216-101500/gif');
    // read by the panel shown with no movie chosen, then by the movie's
    http.match('api/chat/movie/ffmpeg').forEach((request) => request.flush(FFMPEG));
    http.match('api/demos').forEach((request) => request.flush(STATE));
    harness.detectChanges();
    expect(page.querySelector('img.movie')?.getAttribute('src')).toBe('api/demos/file?name=' + GIF.fileName);
    expect(page.textContent).toContain('FFmpeg of the PATH');
    const formats = [...page.querySelectorAll<HTMLInputElement>('input[name=convert-format]')].map((input) => input.value);
    expect(formats, 'its own format aside').toEqual(['mp4', 'webm']);
    page.querySelector<HTMLInputElement>('input[value=webm]')!.click();
    harness.detectChanges();
    page.querySelector<HTMLButtonElement>('.convert button[type=submit]')!.click();
    const convert = http.expectOne('api/demos/convert');
    expect(convert.request.body).toEqual({ name: GIF.fileName, format: 'webm' });
    convert.flush({ ...STATE, conversion: { from: GIF.fileName, to: 'OrderTea-demo-20261216-101500.webm', status: 'converting', failure: null } });
    harness.detectChanges();
    expect(page.textContent).toContain('Converting to OrderTea-demo-20261216-101500.webm…');

    expect(page.querySelector<HTMLButtonElement>('app-delete-button button')!.disabled, 'not while it is converted').toBe(true);
    // the conversion ended
    TestBed.inject(DemosService).state.set(STATE);
    harness.detectChanges();
    page.querySelector<HTMLButtonElement>('app-delete-button button')!.click();
    harness.detectChanges();
    ([...page.querySelectorAll('app-delete-button button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    const deleted = http.expectOne('api/demos/delete');
    expect(deleted.request.body).toEqual({ name: GIF.fileName });
    deleted.flush({ ...STATE, movies: [MP4] });
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/demos');
  });

  it('deals with FFmpeg before any movie is chosen', async () => {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/demos');
    http.expectOne('api/demos').flush({ movies: [], conversion: null, conversions: [] });
    http.expectOne((request) => request.url === 'api/tests').flush([]);
    harness.detectChanges();
    http.expectOne('api/chat/movie/ffmpeg').flush({ ...FFMPEG, inUse: null, formats: ['gif'] });
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    expect(page.textContent).toContain('No demo filmed yet');
    expect(page.querySelector('app-ffmpeg-panel')?.textContent).toContain('Where to get FFmpeg');
  });

  it('films a new demo in Build, its Movie… open on the test chosen', async () => {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/demos/new');
    http.expectOne('api/demos').flush(STATE);
    http.expectOne((request) => request.url === 'api/tests').flush([ORDER_TEA, { name: 'ByHand', demoable: false } as SavedTest]);
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    const select = page.querySelector<HTMLSelectElement>('select')!;
    expect([...select.options].map((option) => option.value), 'tests written by hand are not played').toEqual(['', 'OrderTea']);
    select.value = 'OrderTea';
    select.dispatchEvent(new Event('change'));
    harness.detectChanges();
    page.querySelector<HTMLButtonElement>('form button[type=submit]')!.click();
    const chosen = http.expectOne('api/chat/test');
    expect(chosen.request.body).toEqual({ site: 'shop', name: 'OrderTea' });
    chosen.flush({});
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/build');
    expect(TestBed.inject(BuildDraftService).movieAsked()).toBe(true);
  });
});
