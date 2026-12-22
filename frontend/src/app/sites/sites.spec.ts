import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Site } from '../api.service';
import { SiteSelectionService } from '../site-selection.service';
import { SiteDetail } from './site-detail';
import { Sites } from './sites';

const SHOP: Site = { id: 'shop', name: 'The shop', url: 'https://shop.example/', loginSet: true, variantsMaySend: false };
const BLOG: Site = { id: 'blog', name: 'The blog', url: 'https://blog.example/', loginSet: false, variantsMaySend: false };

describe('Sites', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'sites', component: Sites, children: [{ path: '', component: SiteDetail }, { path: ':id', component: SiteDetail }] }], withComponentInputBinding()),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }),
  );

  /** Sites opened at that address, the sites answered: the shop in use. */
  async function opened(url: string, sites: Site[] = [SHOP, BLOG]) {
    const selection = TestBed.inject(SiteSelectionService);
    const http = TestBed.inject(HttpTestingController);
    http.match('api/sites').forEach((request) => request.flush(sites));
    if (sites.length) selection.select('shop');
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl(url);
    http.match('api/workspace').forEach((request) => request.flush({ folder: '/home/me/.jtests/workspace' }));
    http.match((request) => request.url === 'api/sites/map').forEach((request) => request.flush({ site: request.request.params.get('site'), pages: 0, analysedAt: '', notes: '', markdown: '', file: '', running: false }));
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;
    return { harness, http, page, button, selection };
  }

  it('lists the sites, the one in use marked, and shows the one chosen beside the list', async () => {
    const { harness, http, page, button, selection } = await opened('/sites');
    const rows = [...page.querySelectorAll('a.item')].map((row) => [...row.children].map((part) => part.textContent?.trim()));
    expect(rows).toEqual([['The shop', 'https://shop.example/', 'in use'], ['The blog', 'https://blog.example/']]);
    expect(page.textContent).toContain('Choose a site in the list');
    expect(page.textContent).toContain('The tests are kept in /home/me/.jtests/workspace.');
    const list = page.querySelector('app-list-panel');

    await harness.navigateByUrl('/sites/blog');
    http.match((request) => request.url === 'api/sites/map').forEach((request) => request.flush({ site: 'blog', pages: 0, analysedAt: '', notes: '', markdown: '', file: '', running: false }));
    harness.detectChanges();
    expect(page.querySelector('app-list-panel'), 'the list is not made again').toBe(list);
    expect(page.querySelector('.detail-head')?.textContent).toContain('The blog');
    const actions = [...page.querySelectorAll('.detail-actions button')].map((b) => b.textContent?.trim());
    expect(actions, 'the main action first, Delete last').toEqual(['Use this site', 'Open the site', 'Delete']);
    expect(page.textContent).toContain('none given');
    button('Use this site')?.click();
    expect(selection.selectedId()).toBe('blog');
  });

  it('gives the site’s login for the session, its fields kept out of password managers', async () => {
    const { harness, http, page, button } = await opened('/sites/blog');
    button('Give it')?.click();
    harness.detectChanges();
    const [login, password] = [...page.querySelectorAll('form.row input')] as HTMLInputElement[];
    expect(login.getAttribute('autocomplete')).toBe('off');
    expect(password.type).toBe('password');
    login.value = 'alice';
    login.dispatchEvent(new Event('input'));
    password.value = 'secret';
    password.dispatchEvent(new Event('input'));
    harness.detectChanges();
    button('Use it')?.click();
    const given = http.expectOne('api/sites/login');
    expect(given.request.body).toEqual({ site: 'blog', username: 'alice', password: 'secret' });
    given.flush({ ...BLOG, loginSet: true });
    harness.detectChanges();
    expect(page.textContent).toContain('given for this session');
  });

  it('keeps an address being typed when the site’s login is given, and drops the last site’s message', async () => {
    const { harness, http, page, button } = await opened('/sites/blog');
    const url = page.querySelectorAll<HTMLInputElement>('form.stack-tight input')[1];
    url.value = 'https://blog.example/fr/';
    url.dispatchEvent(new Event('input'));
    harness.detectChanges();
    button('Give it')?.click();
    harness.detectChanges();
    const [login, password] = [...page.querySelectorAll('form.row input')] as HTMLInputElement[];
    login.value = 'alice';
    login.dispatchEvent(new Event('input'));
    password.value = 'secret';
    password.dispatchEvent(new Event('input'));
    harness.detectChanges();
    button('Use it')?.click();
    http.expectOne('api/sites/login').flush({ ...BLOG, loginSet: true });
    harness.detectChanges();
    expect(page.querySelectorAll<HTMLInputElement>('form.stack-tight input')[1].value, 'the address typed is kept').toBe('https://blog.example/fr/');

    button('Delete')?.click();
    harness.detectChanges();
    ([...page.querySelectorAll('.confirm button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    http.expectOne('api/sites/delete').flush({ error: 'This site has tests and suites: delete them first.' }, { status: 409, statusText: 'Conflict' });
    harness.detectChanges();
    expect(page.textContent).toContain('delete them first');
    await harness.navigateByUrl('/sites/shop');
    http.match((request) => request.url === 'api/sites/map').forEach((request) => request.flush({ site: 'shop', pages: 0, analysedAt: '', notes: '', markdown: '', file: '', running: false }));
    harness.detectChanges();
    expect(page.textContent, 'the message was about the other site').not.toContain('delete them first');
  });

  it('asks again in the page before deleting a site, and says why the server refuses', async () => {
    const { harness, http, page, button } = await opened('/sites/shop');
    button('Delete')?.click();
    harness.detectChanges();
    expect(page.querySelector('.confirm')?.textContent).toContain('Delete the site The shop? Its runs go too');
    ([...page.querySelectorAll('.confirm button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    http.expectOne('api/sites/delete').flush({ error: 'This site has tests and suites: delete them first.' }, { status: 409, statusText: 'Conflict' });
    harness.detectChanges();
    expect(page.querySelector('[role=alert]')?.textContent).toContain('delete them first');
  });

  it('adds a new site, then shows it', async () => {
    const { harness, http, page, button } = await opened('/sites/new');
    expect(page.querySelector('.detail-head')?.textContent).toContain('New site');
    const [name, url] = [...page.querySelectorAll('form input')] as HTMLInputElement[];
    name.value = 'The wiki';
    name.dispatchEvent(new Event('input'));
    url.value = 'https://wiki.example/';
    url.dispatchEvent(new Event('input'));
    harness.detectChanges();
    button('Create site')?.click();
    const saved = http.expectOne('api/sites/save');
    expect(saved.request.body).toEqual({ id: '', name: 'The wiki', url: 'https://wiki.example/' });
    saved.flush({ id: 'the-wiki', name: 'The wiki', url: 'https://wiki.example/', loginSet: false, variantsMaySend: false });
    await harness.fixture.whenStable();
    expect(TestBed.inject(Router).url).toBe('/sites/the-wiki');
  });

  it('deletes every site checked, one after the other, and stops at one refused: the list read again, it still checked', async () => {
    const { harness, http, page, button } = await opened('/sites');
    page.querySelector<HTMLInputElement>('app-check-all input')!.click();
    harness.detectChanges();
    expect(page.querySelector('.bulk')?.textContent).toContain('2 chosen');
    button('Delete')?.click();
    harness.detectChanges();
    expect(page.querySelector('.confirm')?.textContent).toContain('Delete 2 sites? Their runs go too; their tests and suites must be deleted first.');
    ([...page.querySelectorAll('.confirm button')].find((b) => b.textContent?.trim() === 'Delete') as HTMLButtonElement).click();
    http.expectOne((request) => request.url === 'api/sites/delete' && request.body.site === 'shop').flush({});
    http.expectOne((request) => request.url === 'api/sites/delete' && request.body.site === 'blog')
      .flush({ error: 'This site has tests and suites: delete them first.' }, { status: 409, statusText: 'Conflict' });
    http.expectOne('api/sites').flush([BLOG]);
    harness.detectChanges();
    expect([...page.querySelectorAll('.error')].map((error) => error.textContent), 'said once').toEqual([expect.stringContaining('delete them first')]);
    expect([...page.querySelectorAll('a.item .item-name')].map((name) => name.textContent?.trim())).toEqual(['The blog']);
    expect(page.querySelector('.bulk')?.textContent, 'the one refused stays checked').toContain('1 chosen');
  });
});
