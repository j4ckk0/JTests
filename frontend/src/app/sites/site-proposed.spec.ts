import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, withComponentInputBinding } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { SiteProposals } from '../api.service';
import { SiteProposed } from './site-proposed';

const IDLE = { running: false, title: '', done: 0, of: 0, pausing: false, note: '' };
const STATE: SiteProposals = {
  site: 'shop',
  purpose: '',
  analysedAt: '2026-12-26 15:01',
  complete: true,
  suite: '',
  building: IDLE,
  tests: [
    { key: 'a', kind: 'form', title: 'Add product', does: 'Type "Test-Name-…" in the field "Name"', writes: true, test: '', why: '' },
    { key: 'b', kind: 'page', title: 'Open Vets', does: 'Click the link "Vets"', writes: false, test: '', why: '' },
    { key: 'c', kind: 'page', title: 'Open Owners', does: 'Click the link "Owners"', writes: false, test: 'OpenOwners', why: '' },
  ],
};

describe('SiteProposed', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'sites/:id/proposed', component: SiteProposed }], withComponentInputBinding()),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    }),
  );

  async function opened(state: SiteProposals = STATE, loginSet = true) {
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/sites/shop/proposed');
    http.match('api/sites').forEach((request) => request.flush([{ id: 'shop', name: 'The shop', url: 'https://shop.example/', loginSet, variantsMaySend: false }]));
    http.expectOne((request) => request.url === 'api/proposed').flush(state);
    harness.detectChanges();
    const page = harness.routeNativeElement!;
    const button = (text: string) => [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;
    const box = (label: string) => page.querySelector(`input[aria-label="${label}"]`) as HTMLInputElement;
    return { harness, http, page, button, box };
  }

  it('builds the tests ticked, in the list’s order, a built one shown with its test', async () => {
    const { harness, http, page, button, box } = await opened();
    expect(page.textContent).toContain('leaves something on the site');
    expect(box('Choose: Open Owners'), 'built already').toBeNull();
    expect(page.querySelector('a[href="/tests/OpenOwners"]')).not.toBeNull();
    expect(button('Build the chosen test')).toBeUndefined();
    box('Choose: Open Vets').click();
    box('Choose: Add product').click();
    harness.detectChanges();
    button('Build the 2 chosen tests')?.click();
    const sent = http.expectOne('api/proposed/build');
    expect(sent.request.body).toEqual({ site: 'shop', tests: ['a', 'b'] });
    sent.flush({ ...STATE, building: { ...IDLE, running: true, title: 'Add product', of: 2 } });
    harness.detectChanges();
    expect(page.textContent).toContain('Test 1 of 2: Add product');
    expect(box('Choose: Open Vets').disabled).toBe(true);
    button('Stop')?.click();
    http.expectOne('api/proposed/stop').flush({ ...STATE, building: { ...IDLE, note: 'Stopped' }, tests: [{ ...STATE.tests[0], why: 'It led elsewhere.' }] });
    harness.detectChanges();
    expect(page.textContent).toContain('It led elsewhere.');
  });

  it('asks the model what the site is for only when the user does', async () => {
    const { harness, http, page, button } = await opened();
    http.expectNone('api/proposed/purpose');
    button('Ask the model')?.click();
    http.expectOne('api/proposed/purpose').flush({ ...STATE, purpose: 'Owners book visits.' });
    harness.detectChanges();
    expect(page.querySelector('.purpose')?.textContent).toContain('Owners book visits.');
  });

  it('says what is missing: a map, the login', async () => {
    const { page } = await opened({ ...STATE, analysedAt: '', tests: [] });
    expect(page.textContent).toContain('Analyse the site first');
  });

  it('says the login is not given', async () => {
    const { page } = await opened(STATE, false);
    expect(page.textContent).toContain('login is not given for this session');
  });
});
