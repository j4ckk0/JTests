import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { VariantOutcome, VariantsPlay } from '../api.service';
import { TestVariants } from './test-variants';

const NOT_ALLOWED: VariantsPlay = { site: 'bank', mayPlay: false, test: '', running: false, played: 0, of: 0, note: '', outcomes: [] };
const DAILY_LIMIT: VariantOutcome = {
  name: 'PayRentStep3Max', step: 3, family: 'limit', kind: 'max', walk: [], caption: 'Type the amount → “5000”', verdict: 'differs', found: true, keep: 'check', at: 5, why: '',
  base: null,
  seen: { url: 'https://bank.example/transfer', status: 422, title: 'Transfer', headings: ['New transfer'], messages: ['Above your daily limit of 1000.'],
    invalidFields: [], dialogs: [], scriptErrors: [], failedRequests: [] },
  checks: [
    { number: 5, action: 'expect_visible', target: 'text "Above your daily limit of 1000."', value: null, caption: '“Above your daily limit of 1000.” is shown', shown: '', check: true },
    { number: 5, action: 'expect_visible', target: 'text "New transfer"', value: null, caption: '“New transfer” is shown', shown: '', check: true },
  ],
  errors: [],
};

describe('TestVariants', () => {
  beforeEach(() => TestBed.configureTestingModule({ imports: [TestVariants], providers: [provideHttpClient(), provideHttpClientTesting()] }));

  async function shown(play: VariantsPlay) {
    const fixture = TestBed.createComponent(TestVariants);
    fixture.componentRef.setInput('site', 'bank');
    fixture.componentRef.setInput('test', 'PayRent');
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne((request) => request.url === 'api/variants').flush(play);
    await fixture.whenStable();
    fixture.detectChanges();
    return { page: fixture.nativeElement as HTMLElement, http, fixture };
  }

  const button = (page: HTMLElement, text: string) =>
    [...page.querySelectorAll('button')].find((b) => b.textContent?.trim() === text) as HTMLButtonElement | undefined;

  it('warns that the variants send the site\'s forms, and plays them once the user lets them', async () => {
    const { page, http } = await shown(NOT_ALLOWED);
    expect(page.textContent).toContain('the site may keep what they do');
    expect(button(page, 'Play the monkey test')).toBeUndefined();
    button(page, "Allow sending this site's forms, then play the monkey test")?.click();
    const allowed = http.expectOne('api/variants/allow');
    expect(allowed.request.body).toEqual({ site: 'bank', allowed: true });
    allowed.flush({ ...NOT_ALLOWED, mayPlay: true });
    const played = http.expectOne('api/variants/play');
    expect(played.request.body).toEqual({ site: 'bank', test: 'PayRent' });
  });

  it('shows how the site took each variant, and keeps one as a test with the check chosen', async () => {
    const { page, http, fixture } = await shown({ ...NOT_ALLOWED, mayPlay: true, test: 'PayRent', played: 1, of: 1, outcomes: [DAILY_LIMIT] });
    expect(page.textContent).toContain("Not the test's page at step 5");
    expect(page.textContent).toContain('The page says “Above your daily limit of 1000.”');
    expect(page.textContent).toContain('The page was served with status 422');
    const radios = page.querySelectorAll<HTMLInputElement>('input[type=radio]');
    radios[1].click();
    fixture.detectChanges();
    button(page, 'Keep as a test')?.click();
    const kept = http.expectOne('api/variants/keep');
    expect(kept.request.body).toEqual({ site: 'bank', variant: 'PayRentStep3Max', check: 1 });
    kept.flush({ ...NOT_ALLOWED, mayPlay: true, test: 'PayRent', outcomes: [DAILY_LIMIT] });
    await fixture.whenStable();
    fixture.detectChanges();
    expect(page.textContent).toContain('PayRentStep3Max kept as a test');
  });

  it('reads another way to a step the other way round: taken as the test, it works; otherwise it does not, and is not kept', async () => {
    const works: VariantOutcome = { ...DAILY_LIMIT, name: 'PayRentStep2DirectAddress', step: 2, family: 'route', kind: 'direct_address',
      caption: 'Open a new transfer → /transfer', verdict: 'same', found: false, keep: 'whole', checks: [] };
    const fails: VariantOutcome = { ...DAILY_LIMIT, name: 'PayABillStep2DirectAddress', step: 2, family: 'route', kind: 'direct_address',
      caption: 'Open the bills → /bills', verdict: 'differs', found: true, keep: 'none', at: 2 };
    const { page } = await shown({ ...NOT_ALLOWED, mayPlay: true, test: 'PayRent', outcomes: [works, fails] });
    const items = [...page.querySelectorAll('.outcomes > li')];
    expect(items[0].textContent).toContain('Works this way too');
    expect(items[1].textContent).toContain('Does not work this way, at step 2');
    expect(items[1].querySelector('button')).toBeNull();
  });

  it('lists the clicks of a random walk and says where it broke the site', async () => {
    const broke: VariantOutcome = { ...DAILY_LIMIT, name: 'FloorStep2Random', step: 2, family: 'random', kind: 'random', caption: 'Click “Help desk”',
      walk: ['Click “Help desk”'], verdict: 'broke', found: true, keep: 'none', at: 2, checks: [], errors: ['GET /helpdesk → 500'] };
    const { page } = await shown({ ...NOT_ALLOWED, mayPlay: true, test: 'PayRent', outcomes: [broke] });
    expect(page.textContent).toContain('1 random click');
    expect(page.textContent).toContain('Broke the site at step 2');
    expect(page.textContent).toContain('Error not in the test: GET /helpdesk → 500');
    expect(page.querySelector('.outcomes button')).toBeNull();
  });

  it('follows a play under way, and shows nothing of another test\'s', async () => {
    const { page } = await shown({ ...NOT_ALLOWED, mayPlay: true, test: 'OtherTest', running: true, played: 2, of: 9, outcomes: [DAILY_LIMIT] });
    expect(page.textContent).toContain('Variant 2 of 9');
    expect(page.textContent).not.toContain("Not the test's page at step 5");
  });
});
