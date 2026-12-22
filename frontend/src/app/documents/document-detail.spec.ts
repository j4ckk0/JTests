import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { DocumentsAnswer } from '../api.service';
import { BuildDraftService } from '../build/build-draft.service';
import { SiteSelectionService } from '../site-selection.service';
import { answerSharedState } from '../testing';
import { DocumentDetail } from './document-detail';
import { Documents } from './documents';

const NOTHING: DocumentsAnswer = {
  site: 'shop', askFirst: false, siteAnalysed: true, smallModel: false, continuable: ['AddToCart'], reading: { document: '', running: false, done: 0, of: 0, note: '' }, documents: [],
};
const MANUAL: DocumentsAnswer = {
  ...NOTHING,
  reading: { document: 'TeaShopManual', running: false, done: 3, of: 3, note: '' },
  documents: [{
    name: 'TeaShopManual', file: 'Tea shop manual.md', partsUnread: 0, suite: true, proposals: [
      { request: 'Log in with a wrong password and check that an error is shown', section: 'Logging in', chosen: true, test: '', built: false, after: '' , actions: ['Log in with a wrong password and check that an error is shown'] },
      { request: 'Pay with an expired card and check that "Card expired" is shown', section: 'Paying', chosen: true, test: 'PayWithAnExpiredCard', built: true, after: '' , actions: ['Pay with an expired card and check that "Card expired" is shown'] },
      { request: 'Empty the basket and check that it is empty', section: 'The basket', chosen: false, test: '', built: false, after: '' , actions: ['Empty the basket and check that it is empty'] },
    ],
  }],
};

describe('DocumentDetail', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter(
          [
            { path: 'documents', component: Documents, children: [{ path: '', component: DocumentDetail }, { path: ':name', component: DocumentDetail }] },
            { path: 'build', children: [] },
          ],
          withComponentInputBinding(),
        ),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }),
  );

  /** The view on a document, or on "new" to add one; the answer as the server gives it. */
  async function opened(answer: DocumentsAnswer, shown = answer.documents.length ? answer.documents[0].name : 'new') {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/documents/' + shown);
    http.expectOne((request) => request.url === 'api/documents').flush(answer);
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;
    return { harness, http, page, button };
  }

  it('asks once before a document goes to a model on the internet', async () => {
    const { harness, http, page, button } = await opened({ ...NOTHING, askFirst: true });
    expect(page.textContent).toContain("the document's text would be sent to it");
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

  it('shows the document added once it is read', async () => {
    const { harness, http, page } = await opened(NOTHING);
    const picker = page.querySelector('input[type=file]') as HTMLInputElement;
    Object.defineProperty(picker, 'files', { value: [new File(['# Tea'], 'Tea shop manual.md')] });
    picker.dispatchEvent(new Event('change'));
    http.expectOne((request) => request.url === 'api/documents/read').flush({ ...NOTHING, reading: { document: 'TeaShopManual', running: true, done: 0, of: 3, note: '' } });
    harness.detectChanges();
    expect(page.querySelector('.items')?.textContent, 'the list says it is being read').toContain('TeaShopManual');
    await new Promise((done) => setTimeout(done, 1700));
    http.expectOne((request) => request.url === 'api/documents').flush(MANUAL);
    await harness.fixture.whenStable();
    harness.detectChanges();
    expect(TestBed.inject(Router).url).toBe('/documents/TeaShopManual');
  });

  it('says what Documents is for when no document is chosen', async () => {
    const { page } = await opened(MANUAL, '');
    expect(page.textContent).toContain('Choose a document in the list, or + Add a document to read one.');
  });

  it('says when the site has no such document', async () => {
    const { page } = await opened(MANUAL, 'Gone');
    expect(page.textContent).toContain('This site has no document Gone.');
  });

  it('asks to analyse the site first when it has no map, the model naming its pages from it', async () => {
    expect((await opened({ ...NOTHING, siteAnalysed: false })).page.querySelector('.hint')?.textContent).toContain('Analyse the site first');
  });

  it('says nothing of the map once the site is analysed', async () => {
    expect((await opened(NOTHING)).page.querySelector('.hint')).toBeNull();
  });

  it('says how many parts of a stopped document were left unread', async () => {
    const stopped = { ...MANUAL, documents: [{ ...MANUAL.documents[0], partsUnread: 14 }] };
    expect((await opened(stopped)).page.querySelector('.unread')?.textContent?.trim())
      .toBe('14 parts of the document were not read: no test was proposed from them.');
  });

  it('says on the document why its reading stopped short, as the add panel would have', async () => {
    const stopped = { ...MANUAL, reading: { ...MANUAL.reading, note: 'Stopped: the tests proposed until then are kept.' } };
    expect((await opened(stopped)).page.querySelector('.reading-note')?.textContent?.trim()).toBe('Stopped: the tests proposed until then are kept.');
  });

  it('says nothing of unread parts for a document read whole', async () => {
    expect((await opened(MANUAL)).page.querySelector('.unread')).toBeNull();
  });

  it('shows the tests proposed, keeps the choice, and opens Build on the document, which makes the chosen ones in turn', async () => {
    const { harness, http, page, button } = await opened(MANUAL);
    expect(page.querySelector('h1')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('Documents of The shop');
    expect([...page.querySelectorAll('h2, h4')].map((heading) => heading.textContent?.trim()))
      .toEqual(['Documents', 'TeaShopManual', '1. Tick the tests you want', '2. Build them']);
    expect(page.querySelector('.detail-head')?.textContent).toContain('Tea shop manual.md');
    expect(page.querySelector('.items a.chosen')?.getAttribute('href'), 'the document shown, chosen in the list').toBe('/documents/TeaShopManual');
    const rows = [...page.querySelectorAll('.proposals > li')];
    expect(rows.map((row) => row.textContent?.replace(/\s+/g, ' ').trim()), 'a tick is the choice; Edit on those not built').toEqual([
      'Log in with a wrong password and check that an error is shown · Logging inEdit',
      'Built Pay with an expired card and check that "Card expired" is shown · PayingPayWithAnExpiredCard',
      'Empty the basket and check that it is empty · The basketEdit',
    ]);
    expect(page.querySelector('a[href="/suites/TeaShopManual"]')).not.toBeNull();

    const boxes = page.querySelectorAll<HTMLInputElement>('.proposals input[type=checkbox]');
    boxes[1].click();
    const chosen = http.expectOne('api/documents/choose');
    expect(chosen.request.body, 'the built one stays chosen').toEqual({ site: 'shop', document: 'TeaShopManual', chosen: [0, 1, 2] });
    const two = { ...MANUAL, documents: [{ ...MANUAL.documents[0], proposals: MANUAL.documents[0].proposals.map((proposal) => ({ ...proposal, chosen: true })) }] };
    chosen.flush(two);
    harness.detectChanges();

    expect(button('Build the chosen test'), 'the built one not counted').toBeUndefined();
    button('Build the 2 chosen tests')!.click();
    await harness.fixture.whenStable();
    http.expectNone('api/documents/build');
    expect(TestBed.inject(Router).url).toBe('/build');
    const draft = TestBed.inject(BuildDraftService);
    expect(draft.fromDocument(), 'Build makes its first chosen not built').toBe('TeaShopManual');
    expect(draft.message(), 'nothing left to send in the message box').toBe('');
  });

  it('asks for a tick before Build', async () => {
    const none = { ...MANUAL, documents: [{ ...MANUAL.documents[0], proposals: MANUAL.documents[0].proposals.map((proposal) => ({ ...proposal, chosen: proposal.built })) }] };
    expect((await opened(none)).page.textContent).toContain('Tick at least one test above.');
  });

  it('says when every test proposed is built', async () => {
    const built = { ...MANUAL, documents: [{ ...MANUAL.documents[0], proposals: [MANUAL.documents[0].proposals[1]] }] };
    const { page, button } = await opened(built);
    expect(page.querySelector('.items .item-what')?.textContent?.trim()).toBe('Tea shop manual.md · 1 test proposed · 1 built');
    expect(page.textContent).toContain('Every test proposed is built.');
    expect([...page.querySelectorAll('button')].some((b) => b.textContent?.includes('chosen test'))).toBe(false);
    expect(button('Choose a document…'), 'adding one is the list\'s').toBeUndefined();
  });

  it('edits a proposal not built yet: its actions one per line, and the test it starts after', async () => {
    const { harness, http, page, button } = await opened(MANUAL);
    const edits = [...page.querySelectorAll('.proposals button')].map((b) => b.textContent?.trim());
    expect(edits, 'a built one is not edited').toEqual(['Edit', 'Edit']);
    button('Edit')!.click();
    harness.detectChanges();
    const box = page.querySelector('.editing textarea') as HTMLTextAreaElement;
    expect(box.value).toBe('Log in with a wrong password and check that an error is shown');
    box.value = 'Click Add to cart on the Backpack\nclick the cart and check that the Backpack is listed';
    box.dispatchEvent(new Event('input'));
    const after = page.querySelector('.editing select') as HTMLSelectElement;
    expect([...after.options].map((option) => option.textContent?.trim())).toEqual(["the site's first page", 'AddToCart']);
    after.value = 'AddToCart';
    after.dispatchEvent(new Event('change'));
    harness.detectChanges();
    button('Save')!.click();
    const edited = http.expectOne('api/documents/edit');
    expect(edited.request.body).toEqual({ site: 'shop', document: 'TeaShopManual', proposal: 0,
      request: 'Click Add to cart on the Backpack\nclick the cart and check that the Backpack is listed' });
    edited.flush(MANUAL);
    const started = http.expectOne('api/documents/after');
    expect(started.request.body).toEqual({ site: 'shop', document: 'TeaShopManual', proposal: 0, after: 'AddToCart' });
    started.flush({ ...MANUAL, documents: [{ ...MANUAL.documents[0], proposals: MANUAL.documents[0].proposals.map((proposal, place) =>
      place === 0 ? { ...proposal, request: 'Click Add to cart on the Backpack; click the cart and check that the Backpack is listed', after: 'AddToCart' } : proposal) }] });
    harness.detectChanges();
    expect(page.querySelector('.editing')).toBeNull();
    expect(page.querySelector('.proposals > li')?.textContent?.replace(/\s+/g, ' ')).toContain('click the cart and check that the Backpack is listed · Logging in · after AddToCart');
  });

  it('opens the edit form on the actions the server split, a quoted message whole', async () => {
    const request = 'Cliquer sur Enregistrer et vérifier que « Commande ; enregistrée » s’affiche';
    const quoted = { ...MANUAL, documents: [{ ...MANUAL.documents[0], proposals: [
      { request, section: '', chosen: false, test: '', built: false, after: '', actions: [request] }] }] };
    const { harness, page, button } = await opened(quoted);
    button('Edit')!.click();
    harness.detectChanges();
    expect((page.querySelector('.editing textarea') as HTMLTextAreaElement).value).toBe(request);
  });

  it('says a small model leaves actions out, and where to choose another', async () => {
    const { page } = await opened({ ...MANUAL, smallModel: true });
    const hint = page.querySelector('.small-model')!;
    expect(hint.textContent).toContain('The model chosen is a small one');
    expect(hint.querySelector('a[href="/model"]')).not.toBeNull();
  });

  it('says nothing of the model when it is not a small one', async () => {
    expect((await opened(MANUAL)).page.querySelector('.small-model')).toBeNull();
  });

  it('chooses every proposal not built yet at once, or none, a built one staying as it is', async () => {
    const { page, http } = await opened(MANUAL);
    const all = page.querySelector<HTMLInputElement>('.proposals')!.parentElement!.querySelector<HTMLInputElement>('label.all input')!;
    expect(all.checked, 'not every one chosen').toBe(false);
    all.click();
    expect(http.expectOne('api/documents/choose').request.body).toEqual({ site: 'shop', document: 'TeaShopManual', chosen: [0, 1, 2] });
  });
});
