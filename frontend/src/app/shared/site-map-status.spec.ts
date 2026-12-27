import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SiteMapView } from '../api.service';
import { SITE, answerSharedState } from '../testing';
import { SiteSelectionService } from '../site-selection.service';
import { SiteMapStatus } from './site-map-status';

const NONE: SiteMapView = {
  site: 'shop', pages: 0, complete: false, analysedAt: '', notes: '', markdown: '', file: '/w/sites/shop/site.md', running: false, found: 0, at: '',
  naming: false, summary: '', describedBy: '', note: '', needsLogin: false,
};

describe('SiteMapStatus', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({ imports: [SiteMapStatus], providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] }),
  );

  async function shown(map: SiteMapView) {
    const fixture = TestBed.createComponent(SiteMapStatus);
    fixture.componentRef.setInput('site', 'shop');
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne((request) => request.url === 'api/sites/map' && request.params.get('site') === 'shop').flush(map);
    TestBed.inject(SiteSelectionService);
    answerSharedState();
    await fixture.whenStable();
    fixture.detectChanges();
    return { page: fixture.nativeElement as HTMLElement, http, fixture };
  }

  const button = (page: HTMLElement, text: string) =>
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;

  it('asks for the site’s login before analysing it, when none was given', async () => {
    const { page, http, fixture } = await shown(NONE);
    TestBed.inject(SiteSelectionService).updated({ ...SITE, loginSet: false });
    fixture.detectChanges();
    button(page, 'Analyse the site')?.click();
    fixture.detectChanges();
    http.expectNone('api/sites/map/analyse');
    const [login, password] = [...page.querySelectorAll('form input')] as HTMLInputElement[];
    login.value = 'standard_user';
    login.dispatchEvent(new Event('input'));
    password.value = 'pw';
    password.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    button(page, 'Log in and analyse')?.click();
    const given = http.expectOne('api/sites/login');
    expect(given.request.body).toEqual({ site: 'shop', username: 'standard_user', password: 'pw' });
    given.flush({ ...SITE, loginSet: true });
    expect(http.expectOne('api/sites/map/analyse').request.body).toEqual({ site: 'shop' });
  });

  it('analyses a site said to have no login without one', async () => {
    const { page, http, fixture } = await shown(NONE);
    TestBed.inject(SiteSelectionService).updated({ ...SITE, loginSet: false });
    button(page, 'Analyse the site')?.click();
    fixture.detectChanges();
    button(page, 'The site has no login: analyse it')?.click();
    http.expectNone('api/sites/login');
    expect(http.expectOne('api/sites/map/analyse').request.body).toEqual({ site: 'shop' });
  });

  it('offers to analyse a site that has no map, and follows the analysis', async () => {
    const { page, http, fixture } = await shown(NONE);
    expect(page.textContent).toContain('No map yet');
    button(page, 'Analyse the site')?.click();
    const started = http.expectOne('api/sites/map/analyse');
    expect(started.request.body).toEqual({ site: 'shop' });
    started.flush({ ...NONE, running: true, found: 0 });
    fixture.detectChanges();
    expect(page.textContent).toContain('Analysing the site… 0 pages found.');
  });

  it('says when the model names the pages found', async () => {
    const { page } = await shown({ ...NONE, running: true, found: 4, naming: true });
    expect(page.textContent).toContain('4 pages found: asking the language model what each one is for…');
    expect(button(page, 'Stop')).toBeDefined();
  });

  it('shows the analysis under way, with Stop', async () => {
    const { page, http } = await shown({ ...NONE, running: true, found: 2, at: '/orders' });
    expect(page.textContent).toContain('Analysing the site… 2 pages found, reading /orders.');
    button(page, 'Stop')?.click();
    expect(http.expectOne('api/sites/map/stop').request.body).toEqual({ site: 'shop' });
  });

  it('says why nothing moves while the site takes no login, with Stop', async () => {
    const { page } = await shown({ ...NONE, running: true, waiting: 'The site takes no login for now: waiting 60 s.' });
    expect(page.textContent).toContain('The site takes no login for now: waiting 60 s.');
    expect(page.textContent).not.toContain('Analysing the site…');
    expect(button(page, 'Stop')).toBeDefined();
  });

  it('tells how many pages a finished map knows, in green, and links to it', async () => {
    const { page } = await shown({ ...NONE, pages: 6, complete: true, analysedAt: '2026-12-09 10:00' });
    const badge = page.querySelector('.badge') as HTMLElement;
    expect(badge.textContent?.trim()).toBe('Its map: 6 pages');
    expect(badge.classList).toContain('passed');
    expect(page.textContent).toContain('analysed 2026-12-09 10:00.');
    expect(page.querySelector('a')?.getAttribute('href')).toBe('/sites/shop/map');
  });

  it('tells a map stopped short apart, and why', async () => {
    const { page } = await shown({ ...NONE, pages: 2, analysedAt: '2026-12-09 10:00', note: 'The site logged JTests out at /bye: the map stops there.' });
    const badge = page.querySelector('.badge') as HTMLElement;
    expect(badge.textContent?.trim()).toBe('Its map: 2 pages, in part');
    expect(badge.classList).not.toContain('passed');
    expect(page.querySelector('a')?.getAttribute('href')).toBe('/sites/shop/map');
    expect(page.textContent).toContain('the map stops there');
    expect(button(page, 'Analyse again')).toBeDefined();
    expect(button(page, 'Give it and analyse again')).toBeUndefined();
  });

  it('offers to give the login when the server says the analysis stopped for want of it', async () => {
    const { page, fixture } = await shown({ ...NONE, pages: 1, analysedAt: '2026-12-09 10:00', note: 'Only the sign-in page is mapped.', needsLogin: true });
    expect(page.textContent).toContain('Only the sign-in page is mapped.');
    button(page, 'Give it and analyse again')?.click();
    fixture.detectChanges();
    expect(page.querySelector('form.ask-login')).not.toBeNull();
  });

  it('reads whether the login is needed from the server, never from the note’s words', async () => {
    const { page } = await shown({ ...NONE, pages: 1, analysedAt: '2026-12-09 10:00',
      note: 'The site asks for a login: give it, then analyse the site again to map the pages behind it.', needsLogin: false });
    expect(button(page, 'Give it and analyse again')).toBeUndefined();
  });
});
