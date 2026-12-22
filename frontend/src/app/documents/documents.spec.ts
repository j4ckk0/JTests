import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { DocumentsAnswer } from '../api.service';
import { routes } from '../app.routes';
import { SiteSelectionService } from '../site-selection.service';
import { answerSharedState } from '../testing';

const TWO: DocumentsAnswer = {
  site: 'shop', askFirst: false, siteAnalysed: true, smallModel: false, accepted: ['txt', 'pdf'], continuable: [],
  reading: { document: '', running: false, done: 0, of: 0, note: '' },
  documents: [
    { name: 'TeaShopManual', file: 'Tea shop manual.md', partsUnread: 0, suite: false, proposals: [
      { request: 'Empty the basket and check that it is empty', section: '', chosen: false, test: '', built: false, after: '' , actions: ['Empty the basket and check that it is empty'] },
      { request: 'Pay and check that the order is paid', section: '', chosen: true, test: 'Pay', built: true, after: '' , actions: ['Pay and check that the order is paid'] },
    ] },
    { name: 'BankSpec', file: 'bank.pdf', partsUnread: 0, suite: false, proposals: [] },
  ],
};

describe('Documents', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ providers: [provideRouter(routes, withComponentInputBinding()), provideHttpClient(), provideHttpClientTesting()] }),
  );

  async function opened(answer: DocumentsAnswer, url = '/documents') {
    TestBed.inject(SiteSelectionService);
    const http = answerSharedState();
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    http.expectOne((request) => request.url === 'api/documents').flush(answer);
    harness.detectChanges();
    return { harness, http, page: harness.routeNativeElement! };
  }

  it('lists the documents read, each with its file and how many of its tests are proposed and built', async () => {
    const { page } = await opened(TWO);
    expect([...page.querySelectorAll('.items .item')].map((row) => row.textContent?.replace(/\s+/g, ' ').trim())).toEqual([
      'TeaShopManualTea shop manual.md · 2 tests proposed · 1 built',
      'BankSpecbank.pdf · 0 tests proposed · 0 built',
    ]);
    expect(page.textContent).toContain('Choose a document in the list, or + Add a document to read one.');
  });

  it('says there is none yet, and + Add a document opens the panel to add one', async () => {
    const { harness, page } = await opened({ ...TWO, documents: [] });
    expect(page.querySelector('.items .empty')?.textContent?.trim()).toBe('No document yet: + Add a document reads one.');
    const add = [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === '+ Add a document')!;
    add.click();
    await harness.fixture.whenStable();
    harness.detectChanges();
    expect(TestBed.inject(Router).url).toBe('/documents/new');
    expect(page.querySelector('h2 + * h2, .detail-head h2')?.textContent?.trim()).toBe('Add a document');
    expect([...page.querySelectorAll('button')].some((b) => b.textContent?.trim() === 'Choose a document…')).toBe(true);
  });

  it('forgets the proposals of the documents checked, and leaves the one shown when it is among them', async () => {
    const { harness, http, page } = await opened(TWO, '/documents/BankSpec');
    const boxes = page.querySelectorAll<HTMLInputElement>('li.checkable input[type=checkbox]');
    boxes[1].click();
    harness.detectChanges();
    expect(page.querySelector('.bulk strong')?.textContent?.trim()).toBe('1 document checked');
    const forget = [...page.querySelectorAll('.bulk button')].find((b) => b.textContent?.trim() === 'Forget the proposals') as HTMLButtonElement;
    forget.click();
    harness.detectChanges();
    (page.querySelector('.bulk .confirm button.danger') as HTMLButtonElement).click();
    const removed = http.expectOne('api/documents/delete');
    expect(removed.request.body).toEqual({ site: 'shop', document: 'BankSpec' });
    removed.flush({ ...TWO, documents: [TWO.documents[0]] });
    http.expectOne((request) => request.url === 'api/documents').flush({ ...TWO, documents: [TWO.documents[0]] });
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/documents');
  });

  it('never shows the documents of a site the user has left', async () => {
    const { harness, page } = await opened({ ...TWO, site: 'another' });
    harness.detectChanges();
    expect(page.querySelectorAll('.items .item').length, "an answer for another site is not this site's").toBe(0);
  });

  it('takes the old address of the document page there', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/suites/document');
    expect(TestBed.inject(Router).url).toBe('/documents');
  });
});
