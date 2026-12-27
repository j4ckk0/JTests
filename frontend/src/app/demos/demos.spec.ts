import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { BuildState, DemosState, FfmpegState, SavedTest } from '../api.service';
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

/** No FFmpeg on this computer; JTests downloads one here. */
const NO_FFMPEG: FfmpegState = {
  inUse: null, formats: ['gif'], chosen: null, downloadSize: 58_722_972,
  download: { status: 'idle', done: 0, total: 0, failure: null },
  buildPage: 'https://github.com/BtbN/FFmpeg-Builds/releases/tag/autobuild-2026-11-30-12-45', whereToGet: 'https://ffmpeg.org/download.html',
};
/** Build's session with no demo filmed: what the Demos view reads of it. */
const SESSION = { testName: '', connection: 'disconnected', demo: null, movie: null } as unknown as BuildState;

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
    http.match('api/ffmpeg').forEach((request) => request.flush(FFMPEG));
    http.match('api/demos').forEach((request) => request.flush(STATE));
    harness.detectChanges();
    expect(page.querySelector('img.movie')?.getAttribute('src')).toBe('api/demos/file?name=' + GIF.fileName);
    expect(page.textContent).toContain('FFmpeg of the PATH');
    const formats = [...page.querySelectorAll<HTMLInputElement>('input[name=convert-format]')].map((input) => input.value);
    expect(formats, 'its own format aside').toEqual(['mp4', 'webm']);
    page.querySelector<HTMLInputElement>('input[value=webm]')!.click();
    harness.detectChanges();
    page.querySelector<HTMLButtonElement>('.convert button[type=submit]')!.click();
    // refused: said in the conversion's panel, under its form
    const refused = http.expectOne('api/demos/convert');
    refused.flush({ error: 'OrderTea-demo-20261216-101500.webm is already there: delete it first to write it again.' }, { status: 409, statusText: 'Conflict' });
    harness.detectChanges();
    const panel = page.querySelector('section.convert') as HTMLElement;
    expect(panel.querySelector('[role=alert]')?.textContent).toContain('is already there: delete it first');
    expect(panel.querySelector('form')!.compareDocumentPosition(panel.querySelector('[role=alert]')!) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    page.querySelector<HTMLButtonElement>('.convert button[type=submit]')!.click();
    const convert = http.expectOne('api/demos/convert');
    expect(convert.request.body).toEqual({ name: GIF.fileName, format: 'webm' });
    convert.flush({ ...STATE, conversion: { from: GIF.fileName, to: 'OrderTea-demo-20261216-101500.webm', status: 'converting', failure: null } });
    harness.detectChanges();
    expect(page.textContent).toContain('Converting to OrderTea-demo-20261216-101500.webm…');
    const status = panel.querySelector('[role=status]')!;
    expect(panel.querySelector('form')!.compareDocumentPosition(status) & Node.DOCUMENT_POSITION_FOLLOWING, 'below the form that asked for it').toBeTruthy();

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
    http.expectOne('api/ffmpeg').flush({ ...FFMPEG, inUse: null, formats: ['gif'] });
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    expect(page.textContent).toContain('No demo filmed yet');
    expect(page.querySelector('app-ffmpeg-panel')?.textContent).toContain('Where to get FFmpeg');
  });

  /** The new demo's page shown, its first reads answered: the movies, the site's tests, Build's session, FFmpeg. */
  async function newDemo(ffmpeg: FfmpegState, session: Partial<BuildState> = {}) {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/demos/new');
    http.expectOne('api/demos').flush(STATE);
    http.expectOne((request) => request.url === 'api/tests').flush([ORDER_TEA, { name: 'ByHand', demoable: false } as SavedTest]);
    http.expectOne('api/chat').flush({ ...SESSION, ...session });
    harness.detectChanges();
    http.expectOne('api/ffmpeg').flush(ffmpeg);
    http.match('api/demos').forEach((request) => request.flush(STATE));
    harness.detectChanges();
    return { http, harness, page: harness.routeNativeElement! };
  }

  const button = (page: HTMLElement, text: string) =>
    [...page.querySelectorAll('button')].find((one) => one.textContent?.trim() === text) as HTMLButtonElement | undefined;

  it('films a new demo here, in the format chosen, and opens its movie once written', async () => {
    const { http, harness, page } = await newDemo(FFMPEG);
    expect(page.textContent).toContain('never a password the page masks');
    const select = page.querySelector<HTMLSelectElement>('form select')!;
    expect([...select.options].map((option) => option.value), 'tests written by hand are not played').toEqual(['', 'OrderTea']);
    select.value = 'OrderTea';
    select.dispatchEvent(new Event('change'));
    page.querySelector<HTMLInputElement>('input[name=movie-format][value=webm]')!.click();
    harness.detectChanges();
    button(page, 'Play and film')!.click();
    const chosen = http.expectOne('api/chat/test');
    expect(chosen.request.body).toEqual({ site: 'shop', name: 'OrderTea' });
    chosen.flush({ ...SESSION, testName: 'OrderTea' });
    const started = http.expectOne('api/chat/demo');
    expect(started.request.body).toEqual({ pauseMs: 2000, movie: 'webm' });
    const movie = { status: 'filming' as const, format: 'webm', fileName: 'OrderTea-demo-20261217-101500.webm', size: 0, failure: null, cut: false };
    started.flush({ ...SESSION, testName: 'OrderTea', demo: { current: 3, over: false, failure: null, playing: true }, movie });
    harness.detectChanges();
    expect(TestBed.inject(BuildDraftService).chosen(), 'Build shows the test it plays').toBe('OrderTea');
    expect(page.textContent).toContain('The demo of OrderTea is filmed in the browser window: step 3.');
    expect(page.textContent).toContain("Don't use the mouse");
    expect(page.querySelector('form'), 'no other demo while this one is filmed').toBeNull();
    TestBed.inject(DemosService).showSession({ ...SESSION, testName: 'OrderTea',
      demo: { current: 2, over: false, failure: null, playing: true, waiting: 'Waiting 60 s.' }, movie });
    harness.detectChanges();
    expect(page.textContent, 'why nothing moves').toContain('Waiting 60 s.');

    button(page, 'Stop')!.click();
    expect(http.expectOne('api/chat/demo/stop').request.method).toBe('POST');
    // written: it comes in the list, its line is put away from the session, and it is opened
    TestBed.inject(DemosService).showSession({ ...SESSION, testName: 'OrderTea', movie: { ...movie, status: 'written', size: 3_000_000 } });
    http.expectOne('api/demos').flush({ ...STATE, movies: [{ ...GIF, fileName: movie.fileName, format: 'webm', when: '2026-12-17T09:15:00Z' }, ...STATE.movies] });
    http.expectOne('api/chat/movie/forget').flush(SESSION);
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/demos/OrderTea-demo-20261217-101500/webm');
  });

  it('follows a demo filmed before the page was opened, and says why its movie could not be written', async () => {
    const filming = { status: 'filming' as const, format: 'gif', fileName: 'OrderTea-demo-20261217-101500.gif', size: 0, failure: null, cut: false };
    const { http, harness, page } = await newDemo(FFMPEG, { testName: 'OrderTea', connection: 'login-by-hand', demo: { current: 2, over: false, failure: null, playing: false }, movie: filming });
    expect(page.textContent).toContain('The demo of OrderTea is filmed in the browser window: step 2.');
    button(page, 'I am logged in')!.click();
    http.expectOne('api/chat/connect/confirm').flush({ ...SESSION, testName: 'OrderTea', connection: 'logged-in', demo: { current: 3, over: false, failure: null, playing: false }, movie: filming });
    harness.detectChanges();
    button(page, 'Play all')!.click();
    const played = http.expectOne('api/chat/demo/play');
    expect(played.request.body).toEqual({ pauseMs: 2000 });
    played.flush({ ...SESSION, testName: 'OrderTea', connection: 'logged-in', demo: { current: 3, over: false, failure: null, playing: true }, movie: filming });
    TestBed.inject(DemosService).showSession({ ...SESSION, movie: { ...filming, status: 'failed', failure: 'The movie could not be written.' } });
    harness.detectChanges();
    expect(page.querySelector('[role=alert]')?.textContent).toContain('The movie could not be written.');
    expect(page.querySelector('form'), 'another demo may be filmed').not.toBeNull();
    button(page, 'Close')!.click();
    expect(http.expectOne('api/chat/movie/forget').request.method).toBe('POST');
  });

  it('downloads FFmpeg on asking, follows its download, then offers WebM, and says its MP4 is not for browsers', async () => {
    const { http, harness, page } = await newDemo(NO_FFMPEG);
    const radios = () => [...page.querySelectorAll<HTMLInputElement>('input[name=movie-format]')];
    expect(radios().map((radio) => [radio.value, radio.checked, radio.disabled])).toEqual([['gif', true, false], ['mp4', false, true], ['webm', false, true]]);
    expect(page.querySelector<HTMLAnchorElement>('a[target=_blank]')?.getAttribute('href')).toBe('https://ffmpeg.org/download.html');
    button(page, 'Download FFmpeg (58.7 MB)')!.click();
    const download = http.expectOne('api/ffmpeg/download');
    expect(download.request.method).toBe('POST');
    download.flush({ ...NO_FFMPEG, download: { status: 'downloading', done: 12_000_000, total: 58_722_972, failure: null } });
    http.match('api/demos').forEach((request) => request.flush(STATE));
    await harness.fixture.whenStable();
    harness.detectChanges();
    expect(page.textContent).toContain('Downloading FFmpeg: 12.0 of 58.7 MB…');
    // followed for as long as it downloads, not only once
    for (const done of [30_000_000, 45_000_000]) {
      await new Promise((resolve) => setTimeout(resolve, 800));
      http.expectOne('api/ffmpeg').flush({ ...NO_FFMPEG, download: { status: 'downloading', done, total: 58_722_972, failure: null } });
      http.match('api/demos').forEach((request) => request.flush(STATE));
      await harness.fixture.whenStable();
      harness.detectChanges();
    }
    expect(page.textContent).toContain('Downloading FFmpeg: 45.0 of 58.7 MB…');
    button(page, 'Cancel')!.click();
    http.expectOne('api/ffmpeg/download/cancel').flush({ ...NO_FFMPEG, download: { status: 'done', done: 58_722_972, total: 58_722_972, failure: null },
      inUse: { source: 'downloaded', program: '/home/me/.jtests/ffmpeg/ffmpeg-n9.1/ffmpeg', h264: false }, formats: ['gif', 'mp4', 'webm'] });
    http.match('api/demos').forEach((request) => request.flush(STATE));
    harness.detectChanges();
    expect(page.textContent).toContain('FFmpeg downloaded by JTests: /home/me/.jtests/ffmpeg/ffmpeg-n9.1/ffmpeg');
    expect(page.textContent).toContain('web browsers do not');
    expect(button(page, 'Download FFmpeg (58.7 MB)')).toBeUndefined();
    expect(radios().map((radio) => radio.disabled)).toEqual([false, false, false]);
  });

  it('uses an FFmpeg of this computer, by its path, and says why one is refused', async () => {
    const { http, harness, page } = await newDemo(NO_FFMPEG);
    button(page, 'Use an FFmpeg of this computer…')!.click();
    harness.detectChanges();
    const field = page.querySelector<HTMLInputElement>('app-ffmpeg-panel input[type=text]')!;
    field.value = '/opt/tools';
    field.dispatchEvent(new Event('input'));
    harness.detectChanges();
    button(page, 'Use it')!.click();
    const chosen = http.expectOne('api/ffmpeg/choose');
    expect(chosen.request.body).toEqual({ path: '/opt/tools' });
    chosen.flush({ error: 'No FFmpeg at /opt/tools: give its program (ffmpeg), or the folder that holds it.' }, { status: 409, statusText: 'Conflict' });
    harness.detectChanges();
    expect(page.querySelector('app-ffmpeg-panel [role=alert]')?.textContent).toContain('No FFmpeg at /opt/tools');
  });

  it('deletes every movie checked', async () => {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/demos');
    http.expectOne('api/demos').flush(STATE);
    http.expectOne((request) => request.url === 'api/tests').flush([ORDER_TEA]);
    http.match('api/ffmpeg').forEach((request) => request.flush(FFMPEG));
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    page.querySelector<HTMLInputElement>('app-check-all input')!.click();
    harness.detectChanges();
    ([...page.querySelectorAll('.bulk button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    harness.detectChanges();
    expect(page.querySelector('.confirm')?.textContent).toContain('Delete 2 movies? Their tests stay.');
    ([...page.querySelectorAll('.confirm button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    http.expectOne((request) => request.url === 'api/demos/delete' && request.body.name === MP4.fileName).flush(STATE);
    http.expectOne((request) => request.url === 'api/demos/delete' && request.body.name === GIF.fileName).flush({ ...STATE, movies: [] });
    harness.detectChanges();
    expect(page.querySelectorAll('a.item').length).toBe(0);
  });
});
