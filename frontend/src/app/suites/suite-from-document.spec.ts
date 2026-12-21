import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { DocumentsAnswer } from '../api.service';
import { BuildDraftService } from '../build/build-draft.service';
import { SiteSelectionService } from '../site-selection.service';
import { answerSharedState } from '../testing';
import { SuiteDetail } from './suite-detail';
import { SuiteFromDocument } from './suite-from-document';
import { Suites } from './suites';

const NOTHING: DocumentsAnswer = {
  site: 'shop', askFirst: false, siteAnalysed: true, reading: { document: '', running: false, done: 0, of: 0, note: '' }, documents: [],
};
const MANUAL: DocumentsAnswer = {
  ...NOTHING,
  reading: { document: 'TeaShopManual', running: false, done: 3, of: 3, note: '' },
  documents: [{
    name: 'TeaShopManual', file: 'Tea shop manual.md', partsUnread: 0, suite: true, proposals: [
      { request: 'Log in with a wrong password and check that an error is shown', section: 'Logging in', chosen: true, test: '', built: false },
      { request: 'Pay with an expired card and check that "Card expired" is shown', section: 'Paying', chosen: true, test: 'PayWithAnExpiredCard', built: true },
      { request: 'Empty the basket and check that it is empty', section: 'The basket', chosen: false, test: '', built: false },
    ],
  }],
};

describe('SuiteFromDocument', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter(
          [
            { path: 'suites', component: Suites, children: [{ path: '', component: SuiteDetail }, { path: 'document', component: SuiteFromDocument }, { path: ':name', component: SuiteDetail }] },
            { path: 'build', children: [] },
          ],
          withComponentInputBinding(),
        ),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }),
  );

  async function opened(answer: DocumentsAnswer) {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/suites/document');
    http.expectOne((request) => request.url === 'api/suites').flush([]);
    http.expectOne((request) => request.url === 'api/tests').flush([]);
    http.expectOne((request) => request.url === 'api/documents').flush(answer);
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;
    return { harness, http, page, button };
  }

  it('asks once before a document goes to a model on the internet', async () => {
    const { harness, http, page, button } = await opened({ ...NOTHING, askFirst: true });
    expect(page.textContent).toContain("the document's text will be sent to it");
    expect(button('Choose a document…')).toBeUndefined();
    button('Let documents be sent to it')?.click();
    const allowed = http.expectOne('api/documents/allow-remote');
    expect(allowed.request.body).toEqual({ site: 'shop', allowed: true });
    allowed.flush(NOTHING);
    harness.detectChanges();
    expect(button('Choose a document…')).toBeDefined();
  });

  it('sends the file chosen as it is, its name and the site beside it', async () => {
    const { harness, http, page } = await opened(NOTHING);
    const picker = page.querySelector('input[type=file]') as HTMLInputElement;
    expect(picker.accept).toContain('.pdf');
    const pdf = new File([new Uint8Array([0x25, 0x50, 0x44, 0x46])], 'Bank manual.pdf', { type: 'application/pdf' });
    Object.defineProperty(picker, 'files', { value: [pdf] });
    picker.dispatchEvent(new Event('change'));
    const read = http.expectOne((request) => request.url === 'api/documents/read');
    expect(read.request.body).toBe(pdf);
    expect(read.request.params.get('site')).toBe('shop');
    expect(read.request.params.get('file')).toBe('Bank manual.pdf');
    expect(read.request.headers.get('Content-Type')).toBe('application/octet-stream');
    read.flush({ ...NOTHING, reading: { document: 'BankManual', running: true, done: 0, of: 3, note: '' } });
    harness.detectChanges();
    expect(page.textContent).toContain('Reading BankManual');
  });

  it('asks to analyse the site first when it has no map, the model naming its pages from it', async () => {
    expect((await opened({ ...NOTHING, siteAnalysed: false })).page.querySelector('.hint')?.textContent).toContain('has not been analysed yet');
  });

  it('says nothing of the map once the site is analysed', async () => {
    expect((await opened(NOTHING)).page.querySelector('.hint')).toBeNull();
  });

  it('says how many parts of a stopped document were left unread', async () => {
    const stopped = { ...MANUAL, documents: [{ ...MANUAL.documents[0], partsUnread: 14 }] };
    expect((await opened(stopped)).page.querySelector('.unread')?.textContent?.trim())
      .toBe('14 parts of the document were not read: no test was proposed from them.');
  });

  it('says nothing of unread parts for a document read whole', async () => {
    expect((await opened(MANUAL)).page.querySelector('.unread')).toBeNull();
  });

  it('shows the tests proposed, keeps the choice, and opens Build on one to build', async () => {
    const { harness, http, page, button } = await opened(MANUAL);
    const rows = [...page.querySelectorAll('.proposals > li')];
    expect(rows.map((row) => row.textContent?.replace(/\s+/g, ' ').trim())).toEqual([
      'Log in with a wrong password and check that an error is shown · Logging inBuild it',
      'Built Pay with an expired card and check that "Card expired" is shown · PayingPayWithAnExpiredCard',
      'Empty the basket and check that it is empty · The basket',
    ]);
    expect(page.querySelector('a[href="/suites/TeaShopManual"]')).not.toBeNull();

    const boxes = page.querySelectorAll<HTMLInputElement>('.proposals input[type=checkbox]');
    boxes[1].click();
    const chosen = http.expectOne('api/documents/choose');
    expect(chosen.request.body, 'the built one stays chosen').toEqual({ site: 'shop', document: 'TeaShopManual', chosen: [0, 1, 2] });
    chosen.flush(MANUAL);
    harness.detectChanges();

    button('Build it')?.click();
    const built = http.expectOne('api/documents/build');
    expect(built.request.body).toEqual({ site: 'shop', document: 'TeaShopManual', proposal: 0 });
    built.flush({ ...MANUAL, documents: [{ ...MANUAL.documents[0], proposals: MANUAL.documents[0].proposals.map((proposal, place) =>
      place === 0 ? { ...proposal, test: 'LogInWithAWrongPassword', built: true } : proposal) }] });
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/build');
    expect(TestBed.inject(BuildDraftService).chosen(), 'the test made, chosen in Build').toBe('LogInWithAWrongPassword');
    expect(TestBed.inject(BuildDraftService).message(), 'in Build\'s message box').toBe('Log in with a wrong password and check that an error is shown');
  });

  it('chooses every proposal not built yet at once, or none, a built one staying as it is', async () => {
    const { page, http } = await opened(MANUAL);
    const all = page.querySelector<HTMLInputElement>('label.all input')!;
    expect(all.checked, 'not every one chosen').toBe(false);
    all.click();
    expect(http.expectOne('api/documents/choose').request.body).toEqual({ site: 'shop', document: 'TeaShopManual', chosen: [0, 1, 2] });
  });
});
